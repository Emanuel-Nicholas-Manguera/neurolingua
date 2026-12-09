package app.neurolingua.mobile;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import ai.onnxruntime.*;

/** Epoch-100 acoustic encoder with CTC prefix search and attention rescoring. */
final class EBranchSpeech {
    private static final int WIDTH = 24;
    private static final double NONE = Double.NEGATIVE_INFINITY;
    private static final class PathScore {
        double blank = NONE, token = NONE;
        double total() { return add(blank, token); }
    }
    private static double add(double a, double b) {
        if (a == NONE) return b;
        if (b == NONE) return a;
        return Math.max(a,b) + Math.log1p(Math.exp(-Math.abs(a-b)));
    }
    // Each UTF-16 code unit holds a shifted piece ID (1..384).
    private static Map<String,PathScore> candidates(float[][] frames) {
        Map<String,PathScore> beam = new LinkedHashMap<>();
        beam.computeIfAbsent("", k -> new PathScore()).blank = 0;
        for (float[] frame : frames) {
            int[] top = new int[8];
            for (int id=1; id<frame.length; id++) {
                for (int j=0; j<top.length; j++) {
                    if (top[j]==0 || frame[id]>frame[top[j]]) {
                        System.arraycopy(top,j,top,j+1,top.length-j-1);
                        top[j]=id;
                        break;
                    }
                }
            }
            Map<String,PathScore> next = new LinkedHashMap<>();
            for (Map.Entry<String,PathScore> entry : beam.entrySet()) {
                String prefix=entry.getKey();
                PathScore old=entry.getValue(), same=next.computeIfAbsent(prefix,k -> new PathScore());
                double total=old.total();
                same.blank=add(same.blank,total+frame[0]);
                int last=prefix.isEmpty()?0:prefix.charAt(prefix.length()-1);
                if(last!=0) same.token=add(same.token,old.token+frame[last]);
                for(int id:top) {
                    double prior=id==last?old.blank:total;
                    if(prior==NONE) continue;
                    PathScore child=next.computeIfAbsent(prefix+(char)id,k -> new PathScore());
                    child.token=add(child.token,prior+frame[id]);
                }
            }
            List<Map.Entry<String,PathScore>> sorted=new ArrayList<>(next.entrySet());
            sorted.sort((a,b)->Double.compare(b.getValue().total(),a.getValue().total()));
            beam.clear();
            for(int i=0;i<Math.min(WIDTH,sorted.size());i++) {
                Map.Entry<String,PathScore> entry=sorted.get(i);
                beam.put(entry.getKey(),entry.getValue());
            }
        }
        return beam;
    }
    private static byte[] asset(Context context,String file) throws IOException {
        try(InputStream in=context.getAssets().open("ebranchformer/"+file);
            ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf=new byte[65536]; int n;
            while((n=in.read(buf))!=-1) out.write(buf,0,n);
            return out.toByteArray();
        }
    }
    static String transcribe(Context context,float[] wave) throws Exception {
        if(wave.length<400) return "";
        OrtEnvironment env=OrtEnvironment.getEnvironment();
        String[] pieces=new String(asset(context,"pieces.txt"),StandardCharsets.UTF_8).split("\\R");
        int boundary=pieces.length+1;
        try(OrtSession.SessionOptions options=new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            try(OrtSession encoder=env.createSession(asset(context,"encoder.onnx"),options);
                OrtSession attention=env.createSession(asset(context,"attention.onnx"),options);
                OnnxTensor input=OnnxTensor.createTensor(env,wave);
                OrtSession.Result result=encoder.run(Collections.singletonMap("wave",input))) {
                OnnxTensor memory=(OnnxTensor)result.get(0);
                float[][] frames=((float[][][])result.get(1).getValue())[0];
                String best="";
                double bestScore=NONE;
                for(Map.Entry<String,PathScore> entry:candidates(frames).entrySet()) {
                    String seq=entry.getKey();
                    long[][] ids=new long[1][seq.length()+1];
                    ids[0][0]=boundary;
                    for(int i=0;i<seq.length();i++) ids[0][i+1]=seq.charAt(i);
                    try(OnnxTensor tokens=OnnxTensor.createTensor(env,ids)) {
                        Map<String,OnnxTensor> args=new HashMap<>();
                        args.put("memory",memory); args.put("ids",tokens);
                        try(OrtSession.Result prediction=attention.run(args)) {
                            float[][] prob=((float[][][])prediction.get(0).getValue())[0];
                            double score=entry.getValue().total()+prob[seq.length()][boundary];
                            for(int i=0;i<seq.length();i++) score+=prob[i][seq.charAt(i)];
                            if(score>bestScore){bestScore=score;best=seq;}
                        }
                    }
                }
                StringBuilder text=new StringBuilder();
                for(int i=0;i<best.length();i++) text.append(pieces[best.charAt(i)-1]);
                return text.toString().replace('▁',' ').trim();
            }
        }
    }
}
