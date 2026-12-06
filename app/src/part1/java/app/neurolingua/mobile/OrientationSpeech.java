package app.neurolingua.mobile;

import java.util.Arrays;
import java.util.regex.Pattern;

/** A short-answer second pass. Only the question type and microphone samples are inputs. */
final class OrientationSpeech {
    private static final int FRAME = WhisperInput.RATE / 100; // 10 ms
    private static final Pattern QUALIFIER = Pattern.compile(
            "\\b(not|no|neither|either|maybe|perhaps|hindi|di|baka|ewan|huwag|don't|don’t|dunno)\\b|\\b(?:or|o)\\s+\\S|\\bdo not know\\b",
            Pattern.CASE_INSENSITIVE);

    record Match(String phrase,String open,float gain,float lead) {}
    record Window(int start,int end) {
        float[] samples(short[] pcm,int keepMs,int quietMs) {
            int keep=keepMs*WhisperInput.RATE/1000;
            int quiet=quietMs*WhisperInput.RATE/1000;
            int left=start-keep, right=end+keep;
            float[] wave=new float[right-left+2*quiet];
            for (int i=Math.max(0,left);i<Math.min(pcm.length,right);i++)
                wave[quiet+i-left]=pcm[i]/32768f;
            return wave;
        }
    }

    static Window window(short[] pcm) {
        if (pcm.length<WhisperInput.RATE/4) return null;
        int count=(pcm.length+FRAME-1)/FRAME;
        double[] rms=new double[count];
        for (int f=0;f<count;f++) {
            double energy=0;
            for (int i=f*FRAME;i<Math.min((f+1)*FRAME,pcm.length);i++) energy+=(double)pcm[i]*pcm[i];
            rms[f]=Math.sqrt(energy/FRAME);
        }
        double[] sorted=rms.clone();
        Arrays.sort(sorted);
        double peak=sorted[count-1],floor=sorted[count/10];
        if (peak<55 || peak<1.8*floor) return null;
        double threshold=Math.max(25,Math.min(peak*.12,Math.max(peak*.035,3*floor)));
        int first=0,last=count-1;
        while (first<count && rms[first]<=threshold) first++;
        while (last>=first && rms[last]<=threshold) last--;
        if (last-first<10 || last-first>450) return null;
        // Retain every internal gap, including deliberate pauses between spelled letters.
        return new Window(first*FRAME,Math.min(pcm.length,(last+1)*FRAME));
    }

    static boolean qualified(String words) { return QUALIFIER.matcher(words).find(); }

    static WhisperInput.Hearing choose(String original,boolean region,Match first,Match second) {
        WhisperInput.Hearing keep=WhisperInput.Hearing.plain(original);
        if (first==null || second==null || !first.phrase().equals(second.phrase())
                || qualified(original) || qualified(first.open()) || qualified(second.open())) return keep;
        String phrase=first.phrase();
        if (original.equalsIgnoreCase(phrase)) return WhisperInput.Hearing.plain(phrase);
        String raw=ExamProtocol.normal(original);
        String candidate=ExamProtocol.normal(phrase);
        if (raw.split(" ").length>5 || (" "+raw+" ").contains(" "+candidate+" ")) return keep;

        // Margins are differences of whole-utterance HMM path costs, not probabilities.
        // A weak reading stays examiner-only. Each proposed phrase must win both boundary treatments.
        float smallerGain=Math.min(first.gain(),second.gain());
        float smallerLead=Math.min(first.lead(),second.lead());
        boolean strong = region ? smallerGain>=8 && smallerLead>=7.5f
                : smallerGain>=4 && smallerLead>=-4 && Math.max(first.lead(),second.lead())>=2.5f;
        boolean plausible = region ? smallerLead>=2 && Math.max(first.gain(),second.gain())>=6
                : plausibleTime(first) || plausibleTime(second);
        if (!strong && !plausible) return keep;
        // If both unrestricted focused readings also support the original wording, let the examiner decide.
        boolean stableOriginal=raw.equals(ExamProtocol.normal(first.open())) && raw.equals(ExamProtocol.normal(second.open()));
        return strong && !stableOriginal ? new WhisperInput.Hearing(phrase,original)
                : new WhisperInput.Hearing(original,phrase);
    }

    private static boolean plausibleTime(Match m) {return m.gain()>=5 && m.lead()>=-4.5f;}
    private OrientationSpeech() {}
}
