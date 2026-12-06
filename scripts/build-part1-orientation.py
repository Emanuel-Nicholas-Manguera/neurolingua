"""Build small whole-utterance HMM graphs for two orientation questions from the frozen Part 1 phone inventory."""
import argparse
import hashlib
import itertools
import json
import math
from pathlib import Path

import kaldifst

LEXICON_SHA = "44bee367011559dfbf26d7d3c6cf208d1250743bca282c5d97092a513e535647"
ALIGNMENT_SHA = "1e153e4f07816cb928e3582d6210707713bbeb0f93c762c9d8e1833489aedaa6"
# English letter names. The training dictionary also uses single letters as articles and words.
LETTERS = {
    "a":"eɪ", "b":"b i", "c":"s i", "d":"d i", "e":"i", "f":"ɛ f", "g":"d͡ʒ i",
    "h":"eɪ t͡ʃ", "i":"aɪ", "j":"d͡ʒ eɪ", "k":"k eɪ", "l":"ɛ l", "m":"ɛ m",
    "n":"ɛ n", "o":"oʊ", "p":"p i", "q":"k j u", "r":"ɑ ɹ", "s":"ɛ s", "t":"t i",
    "u":"j u", "v":"v i", "w":"d ʌ b ə l j u", "x":"ɛ k s", "y":"w aɪ", "z":"z i",
}
VARIANTS = {
    "@n":["e n","ʔ ɛ n"], "@r":["a ɾ","ɑ ɾ","a ɹ","ɔ ɹ","ɑ ɝ"], "@s":["e s"],
    "@l":["e l"], "@m":["e m"], "@z":["z ɛ d"],
    "evening":["i v ə n ɪ ŋ","i v n i ŋ","i v ə n i ŋ"], "gabi":["ɡ a b i"],
    "hatinggabi":["h a t i ŋ ɡ a b i"], "madaling":["m a d a l i ŋ"],
}
DAYPARTS = ["morning","afternoon","evening","midnight","night","umaga","hapon","gabi","tanghali","hatinggabi","madaling araw"]
REGIONS = ["National Capital Region","Metro Manila","Central Luzon","Bicol","Central Visayas","Western Visayas",
           "Eastern Visayas","Cagayan Valley","Ilocos Region","Davao Region","Northern Mindanao","Caraga"]
CODES = ["NCR","CAR","NIR"]

def checked_json(file, digest):
    data=file.read_bytes()
    if hashlib.sha256(data).hexdigest()!=digest:
        raise ValueError(f"{file.name} does not match the Part 1 epoch-89 bundle")
    return json.loads(data)

class PhraseGraph:
    """Each complete path must consume the whole clip, including optional pauses between words or letters."""
    def __init__(self, lexicon, stays, words):
        self.lexicon, self.stays, self.words = lexicon, stays, words
        self.fst=kaldifst.StdVectorFst()
        self.start=self.fst.add_state()
        self.fst.start=self.start
        self.end=self.fst.add_state()
        self.fst.set_final(self.end,0.0)
        self.pauses={}
        self.prefixes={}

    def arc(self, source, target, phone=0, cost=0, word=0):
        self.fst.add_arc(source,kaldifst.StdArc(phone,word,cost,target))

    def pause(self, previous):
        if previous not in self.pauses:
            end,silence=self.fst.add_state(),self.fst.add_state()
            self.arc(previous,end,cost=math.log(2))
            self.arc(previous,silence,1,math.log(2))
            self.arc(silence,silence,1,-math.log(self.stays[0]))
            self.arc(silence,end,cost=-math.log1p(-self.stays[0]))
            self.pauses[previous]=end
        return self.pauses[previous]

    def pronunciations(self, token):
        if token.startswith("@"):
            variants=[LETTERS[token[1:]]]
            result=[]
        else:
            result=[self.lexicon["words"][token],*self.lexicon.get("alternates",{}).get(token,[])]
            variants=[]
        for pronunciation in [*variants,*VARIANTS.get(token,[])]:
            result.append([self.lexicon["phones"].index(p) for p in pronunciation.split()])
        return dict.fromkeys(tuple(p) for p in result)

    def word(self, start, token):
        key=(start,token)
        if key not in self.prefixes:
            end=self.fst.add_state()
            for sequence in self.pronunciations(token):
                state,leave=start,0
                for p in sequence:
                    nxt=self.fst.add_state()
                    self.arc(state,nxt,p+1,leave)
                    self.arc(nxt,nxt,p+1,-math.log(self.stays[p]))
                    state,leave=nxt,-math.log1p(-self.stays[p])
                self.arc(state,end,cost=leave)
            self.prefixes[key]=end
        return self.prefixes[key]

    def add(self, label, spoken=None):
        state=self.start
        for token in (spoken or label.lower()).split():
            state=self.word(self.pause(state),token)
        # All phrases have the same prior. Neither the date nor the user's location enters this graph.
        word=self.words.setdefault(label,len(self.words))
        self.arc(self.pause(state),self.end,word=word)

def spelled(code):
    return " ".join("@"+letter.lower() for letter in code)

def build(run, destination):
    lex=checked_json(run/"lexicon.json",LEXICON_SHA)
    stays=checked_json(run/"alignment.json",ALIGNMENT_SHA)["stay"]
    destination.mkdir(parents=True,exist_ok=True)
    labels={"":0,"<other>":1}
    day,other_day,region,other_region=[PhraseGraph(lex,stays,labels) for _ in range(4)]
    for name in DAYPARTS:
        day.add(name)
    for name in ["good morning","good evening","good afternoon","magandang umaga","magandang hapon","magandang gabi"]:
        day.add(name)
    for name in REGIONS:
        region.add(name)
    for code in CODES:
        region.add(code,spelled(code))
    for phrase in ["living","giving","leaving","having","playing","hearing","reading","eating","even","raining",
                   "i don't know","no","yes","maybe","i am living here"]:
        other_day.add("<other>",phrase)
    for phrase in ["din si our","in soccer","i don't know","no","maybe","pencil"]:
        other_region.add("<other>",phrase)
    # Explicit rivals guard against swallowing a negation, a second answer or a different spelled letter.
    for guards,choices in [(other_day,DAYPARTS),(other_region,[spelled(c) for c in CODES]+[n.lower() for n in REGIONS])]:
        for name in choices:
            for prefix in ["not","hindi","maybe"]:
                guards.add("<other>",prefix+" "+name)
        for a,b in itertools.permutations(choices,2):
            for conjunction in ["or","o"]:
                guards.add("<other>",a+" "+conjunction+" "+b)
    competitors=set()
    for code in CODES:
        for i in range(3):
            competitors.add(spelled(code[:i]+code[i+1:]))
            for letter in LETTERS:
                alt=code[:i]+letter.upper()+code[i+1:]
                if alt not in CODES:
                    competitors.add(spelled(alt))
    for phrase in sorted(competitors):
        other_region.add("<other>",phrase)
    for name,grammar in [("daypart",day),("daypart-other",other_day),("region",region),("region-other",other_region)]:
        grammar.fst.write(str(destination/(name+".fst")))
    (destination/"phrases.txt").write_bytes(("\n".join(labels)+"\n").encode("utf8"))

if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run",type=Path,help="Part 1 directory with lexicon.json and alignment.json")
    parser.add_argument("destination",type=Path)
    args=parser.parse_args()
    build(args.run,args.destination)
