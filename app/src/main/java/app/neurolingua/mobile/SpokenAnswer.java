package app.neurolingua.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.media.*;
import java.util.Arrays;
import java.util.function.Consumer;

/** A recording exists only in memory until transcription completes or the dialog closes. */
final class SpokenAnswer {
    private final Activity activity;
    private final Consumer<String> accept;
    private volatile boolean cancelled, finish;
    private AlertDialog dialog;

    SpokenAnswer(Activity activity, Consumer<String> accept) {
        this.activity=activity;
        this.accept=accept;
    }

    void start() {
        dialog=new AlertDialog.Builder(activity).setTitle("Speak your answer")
                .setMessage("Speak in Filipino, English, or Taglish. Tap Done when finished (30 seconds maximum).")
                .setPositiveButton("Done speaking",null)
                .setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnDismissListener(d -> cancelled=true);
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v -> finish=true);
        new Thread(this::capture,"EBranchformer-answer").start();
    }

    void cancel() {
        cancelled=true;
        if(dialog!=null && dialog.isShowing()) dialog.dismiss();
    }

    private void capture() {
        try {
            float[] samples=new float[16000*30];
            int size=Math.max(4096,AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT));
            AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,
                    AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,size);
            int count=0,peak=0;
            try {
                mic.startRecording();
                short[] chunk=new short[640];
                while(!finish && !cancelled && count<samples.length) {
                    int n=mic.read(chunk,0,Math.min(chunk.length,samples.length-count));
                    if(n<=0) throw new IllegalStateException("Microphone read failed");
                    for(int i=0;i<n;i++) {
                        peak=Math.max(peak,Math.abs((int)chunk[i]));
                        samples[count++]=chunk[i]/32768f;
                    }
                }
            } finally {
                mic.release();
            }
            if(cancelled) return;
            activity.runOnUiThread(()->{
                if(!cancelled){dialog.setMessage("Transcribing on this phone…");dialog.getButton(-1).setEnabled(false);}
            });
            String text=count<1600 || peak<12?"":EBranchSpeech.transcribe(activity,Arrays.copyOf(samples,count));
            activity.runOnUiThread(()->{
                if(cancelled || activity.isDestroyed()) return;
                dialog.dismiss();
                if(text.isEmpty()) message("No answer transcribed. Try speaking again or type your answer.");
                else accept.accept(text);
            });
        } catch(Exception error) {
            android.util.Log.e("EBranchSpeech","Speech capture or recognition failed",error);
            activity.runOnUiThread(()->{
                if(!cancelled && !activity.isDestroyed()){
                    dialog.dismiss();
                    message("Could not transcribe this recording. Try again or type your answer.");
                }
            });
        }
    }
    private void message(String message) {
        android.widget.Toast.makeText(activity,message,android.widget.Toast.LENGTH_LONG).show();
    }
}
