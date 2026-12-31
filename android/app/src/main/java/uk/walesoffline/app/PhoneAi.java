package uk.walesoffline.app;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.genai.common.DownloadCallback;
import com.google.mlkit.genai.common.FeatureStatus;
import com.google.mlkit.genai.common.GenAiException;
import com.google.mlkit.genai.prompt.GenerateContentRequest;
import com.google.mlkit.genai.prompt.Generation;
import com.google.mlkit.genai.prompt.TextPart;
import com.google.mlkit.genai.prompt.java.GenerativeModelFutures;
import com.google.mlkit.genai.summarization.Summarization;
import com.google.mlkit.genai.summarization.SummarizationRequest;
import com.google.mlkit.genai.summarization.Summarizer;
import com.google.mlkit.genai.summarization.SummarizerOptions;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The AI built into some phones (Gemini Nano, through Google's ML Kit). The phone itself says whether it has it.
 * There are two ways to ask it: a written request (newer, kept up to date by Google) and Google's ready-made summary.
 * The first is used where the phone has it, and the other is the backup.
 * state: checking, no, can (needs a one-off download), getting (downloading), ready.
 */
class PhoneAi {
    static final int UNKNOWN = -1, REQUEST = 0, SUMMARY = 1;
    static final String TASK = "Summarise the news article below as exactly three short bullet points in British English. Start each one with \"* \". "
        + "Use only facts stated in the article. Keep names, numbers and dates exactly as written. Do not add an introduction, opinions or anything else.\n\nARTICLE:\n";
    String state = "checking";
    int percent, turn;
    boolean justReady;
    private long total;
    private final int[] has = {UNKNOWN, UNKNOWN};
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private GenerativeModelFutures model;
    private Summarizer summary;

    PhoneAi(Context c, Runnable changed) {
        this.changed = changed;
        try { model = GenerativeModelFutures.from(Generation.INSTANCE.getClient()); }
        catch (RuntimeException e) { has[REQUEST] = FeatureStatus.UNAVAILABLE; }
        try {
            summary = Summarization.getClient(SummarizerOptions.builder(c.getApplicationContext())
                .setInputType(SummarizerOptions.InputType.ARTICLE).setOutputType(SummarizerOptions.OutputType.THREE_BULLETS)
                .setLanguage(SummarizerOptions.Language.ENGLISH).setLongInputAutoTruncationEnabled(true).build());
        } catch (RuntimeException e) { has[SUMMARY] = FeatureStatus.UNAVAILABLE; }
    }

    /** Runs in the background at each start. A phone that is still setting up may say no at first, so it is asked again next time. */
    void check() {
        if (model != null) look(REQUEST, () -> model.checkStatus());
        if (summary != null) look(SUMMARY, () -> summary.checkFeatureStatus());
        checked();
    }

    private void look(int way, java.util.function.Supplier<ListenableFuture<Integer>> ask) {
        try {
            ListenableFuture<Integer> f = ask.get();
            f.addListener(() -> {
                try { has[way] = f.get(); } catch (Exception e) { android.util.Log.w("facts", "status " + way, e); has[way] = FeatureStatus.UNAVAILABLE; }
                checked();
            }, main::post);
        } catch (RuntimeException e) { has[way] = FeatureStatus.UNAVAILABLE; }
    }

    private boolean any(int status) { return has[REQUEST] == status || has[SUMMARY] == status; }

    private void checked() {
        if (any(FeatureStatus.AVAILABLE)) set("ready");
        else if (state.equals("getting") || any(UNKNOWN)) return;
        else set(any(FeatureStatus.DOWNLOADING) ? "getting" : any(FeatureStatus.DOWNLOADABLE) ? "can" : "no");
    }

    private boolean fetchable(int way) { return has[way] == FeatureStatus.DOWNLOADABLE || has[way] == FeatureStatus.DOWNLOADING; }

    void prepare() {
        if (state.equals("can") || state.equals("getting")) get(fetchable(REQUEST) ? REQUEST : SUMMARY);
    }

    private void get(int way) {
        set("getting");
        DownloadCallback d = new DownloadCallback() {
            @Override public void onDownloadStarted(long bytes) { total = bytes; }
            @Override public void onDownloadProgress(long done) {
                int p = total > 0 ? (int) Math.min(99, done * 100 / total) : 0;
                main.post(() -> { if (p != percent) { percent = p; if (state.equals("getting")) changed.run(); } });
            }
            @Override public void onDownloadCompleted() { main.post(() -> { has[way] = FeatureStatus.AVAILABLE; justReady = true; set("ready"); }); }
            @Override public void onDownloadFailed(GenAiException e) { main.post(() -> notGot(way, e)); }
        };
        try { if (way == REQUEST) model.download(d); else summary.downloadFeature(d); }
        catch (RuntimeException e) { notGot(way, e); }
    }

    private void notGot(int way, Exception e) {
        android.util.Log.w("facts", "download " + way, e);
        if (way == REQUEST && fetchable(SUMMARY)) get(SUMMARY);
        else set(any(FeatureStatus.AVAILABLE) ? "ready" : "can");
    }

    void ask(String story, Consumer<JSONObject> answer) {
        int me = ++turn;
        if (story.length() < 420) { reply(me, answer, null, "This story is too short to shorten.", ""); return; }
        if (state.equals("can")) prepare();
        if (!state.equals("ready")) { reply(me, answer, null, "Your phone's AI is still getting ready. Try again in a few minutes.", ""); return; }
        run(me, story, answer, has[REQUEST] == FeatureStatus.AVAILABLE ? REQUEST : SUMMARY, 0, "", 0);
    }

    /** Asks one way. If the phone is busy it waits and asks again; if that way fails it tries the other. */
    private void run(int me, String story, Consumer<JSONObject> answer, int way, int tries, String codes, int first) {
        if (me != turn) return;
        boolean[] done = {false};
        Consumer<Exception> failed = e -> {
            if (done[0] || me != turn) return;
            done[0] = true;
            android.util.Log.w("facts", "failed " + way, e);
            Throwable t = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
            int code = t instanceof GenAiException ? ((GenAiException) t).getErrorCode() : 0;
            if (code == GenAiException.ErrorCode.BUSY && tries < 2) { main.postDelayed(() -> run(me, story, answer, way, tries + 1, codes, first), 2500L * (tries + 1)); return; }
            String all = codes + (codes.isEmpty() ? "" : ", ") + (way == REQUEST ? "A" : "B") + describe(t);
            int why = first == 0 ? code : first;
            if (way == REQUEST && has[SUMMARY] == FeatureStatus.AVAILABLE) { run(me, story, answer, SUMMARY, 0, all, why); return; }
            // Only the backup was on the phone and it failed: fetch the newer way for next time.
            if (way == SUMMARY && fetchable(REQUEST)) { get(REQUEST); reply(me, answer, null, "Your phone's AI is still getting ready. Try again in a few minutes.", all); return; }
            reply(me, answer, null, reason(why), all);
        };
        main.postDelayed(() -> failed.accept(new java.util.concurrent.TimeoutException()), 45000);
        try {
            if (way == REQUEST) {
                GenerateContentRequest.Builder b = new GenerateContentRequest.Builder(new TextPart(TASK + story.substring(0, Math.min(story.length(), 11000))));
                b.setTemperature(0.2f);
                b.setTopK(10);
                b.setMaxOutputTokens(300);
                listen(me, done, answer, failed, model.generateContent(b.build()), r -> r.getCandidates().isEmpty() ? "" : bullets(r.getCandidates().get(0).getText()));
            } else listen(me, done, answer, failed, summary.runInference(SummarizationRequest.builder(story).build()), r -> r.getSummary());
        } catch (RuntimeException e) { failed.accept(e); }
    }

    private <T> void listen(int me, boolean[] done, Consumer<JSONObject> answer, Consumer<Exception> failed, ListenableFuture<T> f, Function<T, String> read) {
        f.addListener(() -> {
            String s;
            try { s = read.apply(f.get()); } catch (Exception e) { failed.accept(e); return; }
            if (s == null || s.trim().isEmpty()) { failed.accept(new IllegalStateException("empty")); return; }
            if (done[0]) return;
            done[0] = true;
            reply(me, answer, s, null, "");
        }, main::post);
    }

    /** Keeps the bullet points and drops anything written around them. */
    static String bullets(String s) {
        StringBuilder points = new StringBuilder(), all = new StringBuilder();
        for (String l : String.valueOf(s).split("\n")) {
            l = l.trim();
            if (l.isEmpty()) continue;
            String p = l.replaceFirst("^([-*\u2022\u2013]|\\d{1,2}[.)])\\s+", "");
            if (!p.equals(l)) points.append("* ").append(p).append('\n');
            all.append("* ").append(p).append('\n');
        }
        return (points.length() > 0 ? points : all).toString().trim();
    }

    /** Google's own error numbers, never any story text. */
    static String describe(Throwable t) {
        if (!(t instanceof GenAiException)) return " " + t.getClass().getSimpleName();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("error type (\\S+) and error code ([\\w-]+)").matcher(String.valueOf(t.getMessage()));
        return " " + ((GenAiException) t).getErrorCode() + (m.find() ? " (" + m.group(1) + " " + m.group(2) + ")" : "");
    }

    static String reason(int code) {
        switch (code) {
            case GenAiException.ErrorCode.REQUEST_PROCESSING_ERROR: case GenAiException.ErrorCode.RESPONSE_PROCESSING_ERROR: case GenAiException.ErrorCode.RESPONSE_GENERATION_ERROR:
                return "Your phone's AI won't shorten this one. It can refuse live pages and some subjects.";
            case GenAiException.ErrorCode.BUSY: return "Your phone's AI is busy. Try again in a minute.";
            case GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED: return "Your phone has limited its AI for now to save battery. Try again later.";
            case GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE: return "Your phone needs more free space for its AI.";
            case GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE: case GenAiException.ErrorCode.AICORE_INCOMPATIBLE: return "Your phone's AI needs an update. Update Android AICore in the Play Store.";
            default: return "Your phone's AI couldn't do this one. Try again in a moment.";
        }
    }

    /** Only the first answer to the latest question counts. */
    private void reply(int me, Consumer<JSONObject> answer, String text, String error, String code) {
        if (me != turn) return;
        turn++;
        try { answer.accept(error == null ? new JSONObject().put("text", text) : new JSONObject().put("error", error).put("code", code)); }
        catch (JSONException e) { throw new IllegalStateException(e); }
    }

    private void set(String s) { state = s; changed.run(); }

    void close() {
        if (summary != null) summary.close();
        if (model != null) model.getGenerativeModel().close();
    }
}
