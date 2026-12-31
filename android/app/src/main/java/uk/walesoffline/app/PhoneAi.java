package uk.walesoffline.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.genai.common.DownloadCallback;
import com.google.mlkit.genai.common.FeatureStatus;
import com.google.mlkit.genai.common.GenAiException;
import com.google.mlkit.genai.summarization.Summarization;
import com.google.mlkit.genai.summarization.SummarizationRequest;
import com.google.mlkit.genai.summarization.Summarizer;
import com.google.mlkit.genai.summarization.SummarizerOptions;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The AI built into some phones (Gemini Nano, through Google's ML Kit). The phone itself says whether it has it.
 * state: checking, no, can (needs a one-off download), getting (downloading), ready.
 */
class PhoneAi {
    String state = "checking";
    int percent, turn;
    boolean justReady;
    private long total;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Summarizer ai;

    PhoneAi(Context c, Runnable changed) {
        this.changed = changed;
        try {
            ai = Summarization.getClient(SummarizerOptions.builder(c.getApplicationContext())
                .setInputType(SummarizerOptions.InputType.ARTICLE).setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
                .setLanguage(SummarizerOptions.Language.ENGLISH).setLongInputAutoTruncationEnabled(true).build());
        } catch (RuntimeException e) { ai = null; }
    }

    /** Runs in the background at each start. A phone that is still setting up may say no at first, so it is asked again next time. */
    void check() {
        if (ai == null) { set("no"); return; }
        try {
            ListenableFuture<Integer> f = ai.checkFeatureStatus();
            f.addListener(() -> {
                int s;
                try { s = f.get(); } catch (Exception e) { s = FeatureStatus.UNAVAILABLE; }
                if (state.equals("getting") && s != FeatureStatus.AVAILABLE) return;
                set(s == FeatureStatus.AVAILABLE ? "ready" : s == FeatureStatus.DOWNLOADABLE ? "can" : s == FeatureStatus.DOWNLOADING ? "getting" : "no");
            }, main::post);
        } catch (RuntimeException e) { set("no"); }
    }

    void prepare() {
        if (ai == null || !(state.equals("can") || state.equals("getting"))) return;
        set("getting");
        try {
            ai.downloadFeature(new DownloadCallback() {
                @Override public void onDownloadStarted(long bytes) { total = bytes; }
                @Override public void onDownloadProgress(long done) {
                    int p = total > 0 ? (int) Math.min(99, done * 100 / total) : 0;
                    main.post(() -> { if (p != percent) { percent = p; if (state.equals("getting")) changed.run(); } });
                }
                @Override public void onDownloadCompleted() { main.post(() -> { justReady = true; set("ready"); }); }
                @Override public void onDownloadFailed(GenAiException e) { main.post(() -> set("can")); }
            });
        } catch (RuntimeException e) { set("can"); }
    }

    void ask(String story, Consumer<JSONObject> answer) {
        int me = ++turn;
        if (story.length() < 420) { reply(me, answer, null, "This story is too short to shorten."); return; }
        if (state.equals("can")) prepare();
        if (!state.equals("ready")) { reply(me, answer, null, "Your phone's AI is still getting ready. Try again in a few minutes."); return; }
        main.postDelayed(() -> reply(me, answer, null, "Your phone's AI took too long. Try again."), 60000);
        try {
            ListenableFuture<com.google.mlkit.genai.summarization.SummarizationResult> f = ai.runInference(SummarizationRequest.builder(story).build());
            f.addListener(() -> {
                try { reply(me, answer, f.get().getSummary(), null); }
                catch (Exception e) { android.util.Log.w("facts", "failed", e); reply(me, answer, null, "Your phone's AI couldn't do this one. Try again in a moment."); }
            }, main::post);
        } catch (RuntimeException e) { reply(me, answer, null, "Your phone's AI couldn't do this one. Try again in a moment."); }
    }

    /** Only the first answer to the latest question counts. */
    private void reply(int me, Consumer<JSONObject> answer, String text, String error) {
        if (me != turn) return;
        turn++;
        try { answer.accept(text == null || text.trim().isEmpty() ? new JSONObject().put("error", error == null ? "No answer came back. Try again." : error) : new JSONObject().put("text", text)); }
        catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private void set(String s) { state = s; changed.run(); }

    void close() { if (ai != null) ai.close(); }
}
