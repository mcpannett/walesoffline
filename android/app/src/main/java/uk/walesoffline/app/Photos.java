package uk.walesoffline.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** The widget's small photos: cut to size with round corners, and kept only while their story is in the widget. */
final class Photos {
    private static final int WIDE = 64, HIGH = 44, ROUND = 8;  // As in the widget's layout

    private Photos() { }

    private static File folder(Context c) { File d = new File(c.getCacheDir(), "widget"); d.mkdirs(); return d; }
    private static File file(Context c, String url) { return new File(folder(c), Integer.toHexString(url.hashCode()) + "-" + url.length() + ".png"); }

    static Bitmap saved(Context c, String url) {
        File f = file(c, url);
        return url.isEmpty() || !f.exists() ? null : BitmapFactory.decodeFile(f.getPath());
    }

    /** Gets the photos that are missing, a few at a time, and drops those no longer needed. Says whether there are new ones. */
    static boolean fetch(Context c, Collection<String> urls) {
        Set<String> keep = new HashSet<>();
        ExecutorService work = Executors.newFixedThreadPool(5);
        boolean[] got = {false};
        for (String u : urls) {
            if (!u.startsWith("https://")) continue;
            File f = file(c, u);
            keep.add(f.getName());
            if (f.exists()) continue;
            work.execute(() -> { if (get(c, u, f)) got[0] = true; });
        }
        work.shutdown();
        try { if (!work.awaitTermination(25, TimeUnit.SECONDS)) work.shutdownNow(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        File[] all = folder(c).listFiles();
        if (all != null) for (File f : all) if (!keep.contains(f.getName().replaceAll("\\.part$", ""))) f.delete();
        return got[0];
    }

    private static boolean get(Context c, String url, File to) {
        // The site's own small copy first. Some photos sit on a sister paper's address, which some ad blockers stop: WalesOnline has the same one.
        String own = url.replaceFirst("^https://i2-prod\\.(?!walesonline\\.)[a-z0-9.-]+/(?:.*/)?(article\\d+\\.ece/.+)$", "https://i2-prod.walesonline.co.uk/$1");
        Set<String> tries = new java.util.LinkedHashSet<>(List.of(own.replace("/ALTERNATES/s615/", "/ALTERNATES/s270b/"), own, url));
        for (String u : tries) try {
            Bitmap b = load(u);
            if (b == null) continue;
            File part = new File(to.getPath() + ".part");
            try (FileOutputStream out = new FileOutputStream(part)) { cut(c, b).compress(Bitmap.CompressFormat.PNG, 100, out); }
            return part.renameTo(to);
        } catch (IOException | RuntimeException e) { android.util.Log.w("widget", "no photo: " + e); }
        return false;
    }

    private static Bitmap load(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(5000);
        h.setReadTimeout(6000);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = h.getInputStream()) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) { all.write(b, 0, n); if (all.size() > 3000000) throw new IOException("photo too big"); }
        } finally { h.disconnect(); }
        byte[] d = all.toByteArray();
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(d, 0, d.length, o);
        o.inJustDecodeBounds = false;
        for (o.inSampleSize = 1; o.outWidth / (o.inSampleSize * 2) >= 300; ) o.inSampleSize *= 2;
        return BitmapFactory.decodeByteArray(d, 0, d.length, o);
    }

    /** Fills the small frame. A tall photo keeps its upper part, where faces are. */
    private static Bitmap cut(Context c, Bitmap b) {
        float d = Math.min(3, c.getResources().getDisplayMetrics().density);
        int w = Math.round(WIDE * d), h = Math.round(HIGH * d);
        float s = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate((w - b.getWidth() * s) / 2, (h - b.getHeight() * s) / 4);
        BitmapShader fill = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        fill.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(fill);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawRoundRect(0, 0, w, h, ROUND * d, ROUND * d, p);
        return out;
    }
}
