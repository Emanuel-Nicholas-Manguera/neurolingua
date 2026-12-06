package app.neurolingua.mobile;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.Spinner;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

final class MariaVoice {
    static final int MIC_PERMISSION = 402;
    private enum Mode { IDLE, PLAYING, REPLAYING, OPENING, RECORDING, DECODING }
    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final TextToSpeech tts;
    private android.media.MediaPlayer clip;
    private ExamProtocol.Cue playbackCue;
    private boolean cueFilipino, allowAutoListen = true, allowReplay = true;
    private Mode mode = Mode.IDLE;
    private int sequence;
    private boolean initialized, ttsReady, closed, permissionRequested;
    private int permissionSequence;
    private boolean permissionForHandsFree;
    private String message = "", playback = "";
    private MariaLanguage playbackLanguage = MariaLanguage.EN;
    private WhisperInput turn;
    private Consumer<String> onText;
    private BiConsumer<String, Consumer<Boolean>> onAnswer;
    private final AnswerRecording answer = new AnswerRecording();
    private String speechCriterion = "";
    private WhisperInput.Hearing lastHearing;
    private short[] candidate;
    private Button mic, play, replay;
    private boolean listenAfter, captureLocked;
    private MariaLanguage inputLanguage;
    private TextView status;

    MariaVoice(Activity activity) {
        this.activity = activity;
        tts = new TextToSpeech(activity.getApplicationContext(), result -> main.post(() -> ready(result)));
    }
    private void ready(int result) {
        if (closed) return;
        initialized = true;
        ttsReady = result == TextToSpeech.SUCCESS;
        if (ttsReady) {
            tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { ended(id, true, false); }
                @Override public void onError(String id) { ended(id, false, true); }
                @Override public void onStop(String id, boolean interrupted) { ended(id, false, false); }
            });
        }
        if (mode == Mode.PLAYING && clip == null) startSpeech();
    }

    void bind(Consumer<String> receiver) { bind(receiver,null,null); }
    private void bind(Consumer<String> receiver, MariaLanguage initial, Consumer<MariaLanguage> changed) {
        detach();
        inputLanguage=initial;
        onText = receiver;
        mic = activity.findViewById(R.id.voice_action);
        play = activity.findViewById(R.id.voice_play);
        status = activity.findViewById(R.id.voice_status);
        CheckBox handsFree = activity.findViewById(R.id.voice_hands_free);
        handsFree.setChecked(listenAfter);
        handsFree.setOnCheckedChangeListener((button, checked) -> listenAfter = checked);
        Spinner languages = activity.findViewById(R.id.voice_language);
        String[] names = Arrays.stream(MariaLanguage.values()).map(lang -> lang.label).toArray(String[]::new);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, names);
        languages.setAdapter(adapter);
        languages.setSelection((initial==null ? MariaLanguage.selected(activity) : initial).ordinal());
        languages.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, android.view.View v, int pos, long id) {
                MariaLanguage value=MariaLanguage.values()[pos];
                if (initial==null) value.select(activity);
                else {inputLanguage=value; changed.accept(value);}
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });
        mic.setOnClickListener(v -> {
            if (mode == Mode.RECORDING && turn != null) turn.finish();
            else if (mode == Mode.IDLE) requestRecording(false);
        });
        play.setOnClickListener(v -> {
            if (mode == Mode.PLAYING) interrupt();
            else if (mode == Mode.IDLE && playbackCue != null) speakCue(playbackCue, cueFilipino, allowAutoListen, allowReplay);
            else if (mode == Mode.IDLE) speak(playback, playbackLanguage);
        });
        refresh();
    }

    void bindAssessment(BiConsumer<String, Consumer<Boolean>> receiver) { bindAssessment(receiver,null,null,""); }
    void bindAssessment(BiConsumer<String, Consumer<Boolean>> receiver,MariaLanguage initial,Consumer<MariaLanguage> changed,String criterion) {
        bind(null,initial,changed);
        onAnswer = receiver;
        speechCriterion = criterion;
        replay = activity.findViewById(R.id.replay_answer);
        replay.setOnClickListener(v -> {
            if (mode == Mode.REPLAYING) interrupt();
            else if (mode == Mode.IDLE && answer.available()) replayAnswer();
        });
        refresh();
    }

    boolean hasRecordingFor(String draft) {
        return lastHearing!=null && answer.available() && lastHearing.text().equals(draft);
    }

    String alternativeFor(String draft) {
        return hasRecordingFor(draft) ? lastHearing.alternative() : "";
    }

    void reviewWording(String draft,String wording) {
        if (hasRecordingFor(draft) && !wording.equals(draft))
            lastHearing = new WhisperInput.Hearing(wording,wording.equals(lastHearing.alternative()) ? draft : "");
    }

    void replayAnswer() {
        if (mode==Mode.PLAYING || mode==Mode.REPLAYING) interrupt();
        if (mode!=Mode.IDLE || !answer.available()) return;
        mode = Mode.REPLAYING;
        message = "Playing your recorded answer…";
        refresh();
        try {
            answer.play(main, () -> {
                answer.stopPlayback();
                finish("");
            });
        } catch (IllegalArgumentException | IllegalStateException | UnsupportedOperationException e) {
            answer.stopPlayback();
            finish("Could not replay this recording. Check the transcript or record again.");
        }
    }

    void setPlayback(String text, MariaLanguage language) {
        playbackCue = null;
        playback = text;
        playbackLanguage = language;
        refresh();
    }

    void speak(String text, MariaLanguage language) {
        if (closed || mic == null || text.isEmpty()) return;
        interrupt();
        setPlayback(text, language);
        mode = Mode.PLAYING;
        message = "Reading aloud…";
        refresh();
        if (initialized) startSpeech();
    }

    void speakCue(ExamProtocol.Cue cue, boolean filipino, boolean autoListen, boolean replayable) {
        if (closed) return;
        interrupt();
        playbackCue = cue;
        cueFilipino = filipino;
        playback = cue.text(filipino);
        playbackLanguage = filipino ? MariaLanguage.FIL : MariaLanguage.EN;
        allowAutoListen = autoListen;
        allowReplay = replayable;
        mode = Mode.PLAYING;
        message = "Neo is speaking…";
        refresh();
        String id = Integer.toString(sequence);
        // The original recorded welcome introduces the previous assistant name.
        if (cue == ExamProtocol.Cue.WELCOME) {
            if (initialized) startSpeech();
            return;
        }
        try (android.content.res.AssetFileDescriptor fd = activity.getAssets().openFd(cue.asset(filipino))) {
            clip = new android.media.MediaPlayer();
            clip.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            clip.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
            clip.setOnCompletionListener(player -> { if (player == clip) { releaseClip(); ended(id,true,false); } });
            clip.setOnErrorListener((player,what,extra) -> {
                if (player==clip) { releaseClip(); ended(id,false,true); }
                return true;
            });
            clip.prepare();
            clip.start();
        } catch (java.io.IOException | RuntimeException e) {
            releaseClip();
            if (initialized) startSpeech();
        }
    }

    private void releaseClip() {
        if (clip==null) return;
        clip.release();
        clip=null;
    }

    static Voice chooseVoice(Set<Voice> voices, MariaLanguage language) {
        if (voices == null) return null;
        return voices.stream().filter(v -> {
            String code = v.getLocale().getLanguage();
            boolean matches = language == MariaLanguage.EN || language == MariaLanguage.AUTO
                    ? code.equals("en") : code.equals("fil") || code.equals("tl");
            return matches && !v.isNetworkConnectionRequired() &&
                    (v.getFeatures() == null || !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED));
        }).sorted(Comparator.<Voice>comparingInt(v -> v.getLocale().equals(Locale.US) ? 1 : 0).reversed()
                .thenComparing(Comparator.comparingInt(Voice::getQuality).reversed())
                .thenComparing(Voice::getName)).findFirst().orElse(null);
    }

    private void startSpeech() {
        playWithVoice(ttsReady ? chooseVoice(tts.getVoices(), playbackLanguage) : null);
    }

    void playWithVoice(Voice voice) {
        if (voice == null || tts.setVoice(voice) != TextToSpeech.SUCCESS) {
            finish("Voice unavailable on this phone. Read the text on screen.");
            return;
        }
        if (tts.speak(playback, TextToSpeech.QUEUE_FLUSH, null, Integer.toString(sequence)) != TextToSpeech.SUCCESS) {
            finish("Playback unavailable. Read the text on screen.");
        }
    }

    private void ended(String id, boolean completed, boolean error) {
        main.post(() -> {
            if (mode != Mode.PLAYING || !Integer.toString(sequence).equals(id)) return;
            finish(error ? "Playback unavailable. Read the text on screen." : "");
            if (completed && listenAfter && allowAutoListen && mic != null && activity.hasWindowFocus()) requestRecording(true);
        });
    }

    void lockCapture(boolean locked) { captureLocked=locked;refresh(); }

    private void requestRecording(boolean handsFree) {
        if (captureLocked) return;
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            beginRecording(handsFree);
        } else {
            permissionRequested = true;
            permissionSequence = sequence;
            permissionForHandsFree = handsFree;
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_PERMISSION);
        }
    }

    void permissionResult(boolean granted) {
        if (!permissionRequested || sequence != permissionSequence) return;
        permissionRequested = false;
        if (granted && mic != null && mode == Mode.IDLE) beginRecording(permissionForHandsFree);
        else finish("Microphone permission is needed for speech. You can still type.");
    }

    private void beginRecording(boolean handsFree) {
        final int current = ++sequence;
        final WhisperInput recording = new WhisperInput();
        final String language = (inputLanguage==null ? MariaLanguage.selected(activity) : inputLanguage).whisper;
        final boolean assessment = onAnswer != null;
        final String criterion = speechCriterion;
        turn = recording;
        mode = Mode.OPENING;
        message = "Opening microphone…";
        refresh();
        worker.execute(() -> {
            short[] pcm = null;
            try {
                pcm = recording.capture(handsFree, () -> main.post(() -> {
                    if (sequence != current || closed) return;
                    mode = Mode.RECORDING;
                    message = "Listening…";
                    refresh();
                }));
                main.post(() -> {
                    if (sequence == current) {
                        mode = Mode.DECODING;
                        message = "Transcribing on this phone…";
                        refresh();
                    }
                });
                WhisperInput.Hearing result = WhisperInput.hear(activity.getAssets(), pcm, language, criterion);
                short[] review = assessment && !result.text().isEmpty() ? pcm : null;
                if (main.post(() -> received(current, result, review)) && review != null) pcm = null;
            } catch (Exception | UnsatisfiedLinkError e) {
                main.post(() -> {
                    if (sequence == current) finish("Speech unavailable. Try again or type.");
                });
            } finally {
                if (pcm != null) Arrays.fill(pcm, (short) 0);
            }
        });
    }

    private void received(int current, WhisperInput.Hearing hearing, short[] samples) {
        if (current != sequence || closed) {
            if (samples != null) Arrays.fill(samples, (short) 0);
            return;
        }
        String text = hearing.text();
        finish(text.isEmpty() ? "No clear speech captured. Try again or type." : "Check the transcript.");
        if (samples != null && onAnswer != null) {
            candidate = samples;
            onAnswer.accept(text, keep -> {
                if (candidate != samples) return;
                if (keep) {
                    answer.replace(samples);
                    lastHearing = hearing;
                }
                else Arrays.fill(samples, (short) 0);
                candidate = null;
                refresh();
            });
        } else if (!text.isEmpty() && onText != null) {
            onText.accept(text);
        }
    }

    private void finish(String feedback) {
        turn = null;
        mode = Mode.IDLE;
        message = feedback;
        refresh();
    }
    private void interrupt() {
        ++sequence;
        releaseClip();
        permissionRequested = false;
        if (turn != null) turn.cancel();
        if (ttsReady && mode == Mode.PLAYING) tts.stop();
        answer.stopPlayback();
        if (candidate != null) Arrays.fill(candidate, (short) 0);
        candidate = null;
        finish("");
    }

    void stop() {
        answer.clear();
        lastHearing = null;
        interrupt();
    }

    void detach() {
        stop();
        mic = null; play = null; replay = null; status = null; onText = null; onAnswer = null; playback = ""; playbackCue = null;
        allowReplay = true; allowAutoListen = true; captureLocked=false;
        speechCriterion = "";
    }
    void close() {
        detach();
        closed = true;
        worker.shutdownNow();
        tts.shutdown();
    }
    private void refresh() {
        if (mic == null) return;
        mic.setText(mode == Mode.RECORDING ? "Finish recording" : "Speak");
        mic.setEnabled(!captureLocked && (mode == Mode.IDLE || mode == Mode.RECORDING));
        play.setText(mode == Mode.PLAYING ? "Stop reading" : "Read aloud");
        play.setEnabled((allowReplay || mode == Mode.PLAYING) && !playback.isEmpty() && (mode == Mode.IDLE || mode == Mode.PLAYING));
        if (replay != null) {
            replay.setVisibility(answer.available() ? android.view.View.VISIBLE : android.view.View.GONE);
            replay.setText(mode == Mode.REPLAYING ? R.string.stop_replay : R.string.replay_answer);
            replay.setEnabled(mode == Mode.IDLE || mode == Mode.REPLAYING);
        }
        status.setText(message);
        status.setVisibility(message.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
    }
}
