"""Extract explicit spoken years for corroborating model output without a visit reference."""
import re
from functools import lru_cache

EN_SMALL = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split()
EN_TENS = ("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
FIL_ONES = ("", "isa", "dalawa", "tatlo", "apat", "lima", "anim", "pito", "walo", "siyam")
FIL_TEENS = ("sampu", "labing isa", "labindalawa", "labintatlo", "labing apat", "labinlima",
             "labing anim", "labimpito", "labing walo", "labinsiyam")
FIL_TENS = ("", "", "dalawampu", "tatlumpu", "apatnapu", "limampu", "animnapu", "pitumpu", "walumpu", "siyamnapu")
FIL_PREFIX = ("", "isang", "dalawang", "tatlong", "apat na", "limang", "anim na", "pitong", "walong", "siyam na")


def en(n):
    if n < 20:
        return EN_SMALL[n]
    return (EN_TENS[n // 10] + " " + (EN_SMALL[n % 10] if n % 10 else "")).strip()


def fil(n):
    if n < 10:
        return FIL_ONES[n]
    if n < 20:
        return FIL_TEENS[n - 10]
    return (FIL_TENS[n // 10] + " " + FIL_ONES[n % 10]).strip()


@lru_cache(maxsize=1)
def vocabulary():
    words = {}
    for year in range(1000, 10000):
        thousand, rest = divmod(year, 1000)
        hundred, tail = divmod(rest, 100)
        first, last = divmod(year, 100)
        english = [en(thousand), "thousand"]
        filipino = [FIL_PREFIX[thousand], "libo"]
        if hundred:
            english.extend([en(hundred), "hundred"])
            filipino.append(FIL_PREFIX[hundred] + (" daan" if hundred in (1, 2, 3, 5, 7, 8) else " raan"))
        if tail:
            english.append(en(tail))
            filipino.append(fil(tail))
        words[" ".join(english)] = str(year)
        words[" ".join(filipino)] = str(year)
        if last >= 10:
            words[en(first) + " " + en(last)] = str(year)
        elif last > 0:
            words[en(first) + " oh " + en(last)] = str(year)
    return words


def expressed_years(text):
    text = re.sub(r"['’]t\b", " at ", text.lower())
    tokens = [word for word in re.findall(r"\b\w+\b", text) if word not in ("at", "and")]
    found = set()
    i = 0
    dictionary = vocabulary()
    while i < len(tokens):
        if re.fullmatch("[1-9][0-9]{3}", tokens[i]):
            found.add(tokens[i])
            i += 1
            continue
        for end in range(min(i + 12, len(tokens)), i, -1):
            number = dictionary.get(" ".join(tokens[i:end]))
            if number:
                found.add(number)
                i = end
                break
        else:
            i += 1
    return found
