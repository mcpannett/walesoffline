package uk.walesoffline.app;

import android.content.Context;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;
import org.json.JSONObject;

/** English or Welsh. The app's own words are in cy.json. News text is translated on the phone by Google's ML Kit. */
class Welsh {
    private static JSONObject words;

    /** "", en or cy. Empty, which means English, until the reader has chosen. */
    static String lang(Context c) { return c.getSharedPreferences("lang", 0).getString("lang", ""); }

    static void choose(Context c, String l) { c.getSharedPreferences("lang", 0).edit().putString("lang", l).apply(); }

    /** One of the app's own sentences, in the chosen language. */
    static synchronized String t(Context c, String s) {
        if (!"cy".equals(lang(c))) return s.replace(Brand.OLD, Brand.name(c));
        if (words == null) try (InputStream in = c.getAssets().open("page/cy.json")) { words = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)); }
            catch (IOException | JSONException e) { throw new IllegalStateException(e); }
        return words.optString(s, s).replace(Brand.OLD, Brand.name(c));
    }

    /** "" (off), getting, ready or failed. */
    volatile String state = "";
    private final Runnable changed;
    private Translator tool;
    private volatile boolean closed;

    Welsh(Runnable changed) { this.changed = changed; }

    /** Downloads the Welsh language pack the first time. The reader was told its size. */
    void prepare() {
        if (state.equals("getting") || state.equals("ready")) return;
        if (tool == null) tool = Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.ENGLISH).setTargetLanguage(TranslateLanguage.WELSH).build());
        set("getting");
        tool.downloadModelIfNeeded(new DownloadConditions.Builder().build()).addOnSuccessListener(v -> set("ready")).addOnFailureListener(e -> { android.util.Log.w("welsh", "download failed", e); set("failed"); });
    }

    private void set(String s) { if (closed) return; state = s; changed.run(); }

    /** Waits for the answer, so never call this on the main thread. */
    String translate(String s) throws IOException {
        if (!state.equals("ready")) throw new IOException("not ready");
        try { return Tasks.await(tool.translate(s), 20, TimeUnit.SECONDS); }
        catch (InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException | IllegalStateException e) { throw new IOException(e); }
    }

    void close() { closed = true; state = ""; if (tool != null) tool.close(); }
}
