package app.neurolingua.mobile;

import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The Part 1 acoustic network and its training-time Filipino/English word graph. */
final class VoiceDecoder {
    private static final OrtEnvironment ENV = OrtEnvironment.getEnvironment();
    private static OrtSession session;
    private static ByteBuffer modelBytes;
    private static List<String> vocabulary;
    private static List<String> orientationPhrases;

    private VoiceDecoder() {}

    private static void load(AssetManager assets) throws OrtException, IOException {
        if (session != null) return;
        ArrayList<String> words = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                assets.open("vocab.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) words.add(line);
        }
        try (AssetFileDescriptor fd = assets.openFd("acoustic.onnx");
             FileInputStream stream = fd.createInputStream();
             OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            modelBytes = stream.getChannel().map(FileChannel.MapMode.READ_ONLY, fd.getStartOffset(), fd.getLength());
            session = ENV.createSession(modelBytes, options);
            vocabulary = words;
        }
    }

    static synchronized byte[] transcribe(AssetManager assets, short[] pcm, String language) throws IOException {
        if (pcm.length > 25 * WhisperInput.RATE) throw new IOException("Recording exceeds one turn");
        float[] samples = new float[pcm.length];
        boolean audible = false;
        for (int i = 0; i < pcm.length; i++) {
            samples[i] = pcm[i] / 32768.0f;
            if (pcm[i] != 0) audible = true;
        }
        if (!audible) return new byte[0];
        try {
            load(assets);
            int[] ids = decodeWords(assets, likelihoods(samples));
            if (ids == null) throw new IOException("Could not read the Part 1 word graph");
            return words(ids,0).getBytes(StandardCharsets.UTF_8);
        } catch (OrtException e) {
            throw new IOException("Could not run Part 1 speech recognition", e);
        }
    }

    private static float[] likelihoods(float[] samples) throws OrtException {
        try (OnnxTensor input = OnnxTensor.createTensor(ENV, FloatBuffer.wrap(samples), new long[]{1,1,samples.length});
             OrtSession.Result result = session.run(Collections.singletonMap("waveform", input))) {
            FloatBuffer buffer = ((OnnxTensor) result.get(0)).getFloatBuffer();
            float[] scores = new float[buffer.remaining()];
            buffer.get(scores);
            return scores;
        }
    }

    private static String words(int[] ids,int from) throws IOException {
        StringBuilder text=new StringBuilder();
        for (int i=from;i<ids.length;i++) {
            int id=ids[i];
            if (id<=0 || id>=vocabulary.size()) throw new IOException("Invalid Part 1 word ID");
            if (text.length()>0) text.append(' ');
            text.append(vocabulary.get(id));
        }
        return text.toString();
    }

    static synchronized WhisperInput.Hearing reviewOrientation(AssetManager assets, short[] pcm,
            String criterion, String original) throws IOException {
        OrientationSpeech.Window window=OrientationSpeech.window(pcm);
        if (window==null || OrientationSpeech.qualified(original)) return WhisperInput.Hearing.plain(original);
        if (orientationPhrases==null) {
            List<String> lines=new ArrayList<>();
            try (BufferedReader r=new BufferedReader(new InputStreamReader(
                    assets.open("orientation-speech/phrases.txt"),StandardCharsets.UTF_8))) {
                String line;
                while ((line=r.readLine())!=null) lines.add(line);
            }
            orientationPhrases=lines;
        }
        boolean region="phregion".equals(criterion);
        try {
            OrientationSpeech.Match first=compare(assets,window.samples(pcm,40,0),region);
            if (first==null) return WhisperInput.Hearing.plain(original);
            OrientationSpeech.Match second=compare(assets,window.samples(pcm,20,50),region);
            return OrientationSpeech.choose(original,region,first,second);
        } catch (OrtException e) {
            throw new IOException("Could not compare Part 1 orientation pronunciations",e);
        }
    }

    private static OrientationSpeech.Match compare(AssetManager assets,float[] samples,boolean region)
            throws IOException,OrtException {
        float[] margins=new float[2];
        int[] result=matchOrientation(assets,likelihoods(samples),region,margins);
        if (result==null) throw new IOException("Could not read Part 1 orientation graphs");
        if (result.length==0) return null;
        int phrase=result[0];
        if (phrase<2 || phrase>=orientationPhrases.size()) throw new IOException("Invalid orientation phrase");
        return new OrientationSpeech.Match(orientationPhrases.get(phrase),words(result,1),margins[0],margins[1]);
    }

    private static native int[] decodeWords(AssetManager assets, float[] likelihoods);
    private static native int[] matchOrientation(AssetManager assets,float[] likelihoods,boolean region,float[] margins);
}
