package uk.walesoffline.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.security.MessageDigest;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Finds new versions on this project's GitHub Releases page and installs one when the reader asks.
 * Android itself refuses an update that was not signed with the same key as the installed app.
 */
class Updater {
    static final String LATEST = "https://api.github.com/repos/mcpannett/walesoffline/releases/latest", FILES = "https://github.com/mcpannett/walesoffline/releases/download/";
    static final String CHANNEL = "updates", RESULT = "uk.walesoffline.app.RESULT";
    static final int JOB = 1, NOTE = 1;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static Runnable changed;  // Set while the app is open
    /** "" (nothing going on), checking, getting, installing or failed. */
    static volatile String state = "", why = "";
    static volatile int percent;

    static SharedPreferences saved(Context c) { return c.getSharedPreferences("update", 0); }

    static String now(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
    }

    /** The newer version's number, or "". */
    static String next(Context c) { String v = saved(c).getString("version", ""); return newer(v, now(c)) ? v : ""; }

    /** Versions read like decimals: 3.01 comes after 3.0 and before 3.1. */
    static boolean newer(String a, String b) {
        if (!a.matches("\\d{1,4}(\\.\\d{1,4}){0,3}")) return false;
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int d = part(x, i) - part(y, i);
            if (d != 0) return d > 0;
        }
        return false;
    }

    private static int part(String[] v, int i) { return i >= v.length ? 0 : Integer.parseInt(i == 0 ? v[0] : (v[i] + "0000").substring(0, 4)); }

    static void set(String s, String reason) { state = s; why = reason; MAIN.post(() -> { if (changed != null) changed.run(); }); }

    static JSONObject forPage(Context c) throws JSONException {
        return new JSONObject().put("now", now(c)).put("next", next(c)).put("state", state).put("why", why).put("pct", percent).put("checked", saved(c).getLong("checked", 0))
            .put("notes", next(c).isEmpty() ? "" : saved(c).getString("notes", "")).put("updated", updated(c));
    }

    /** Whether this copy replaced an older one, rather than being a first install. */
    static boolean updated(Context c) {
        try { PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0); return p.lastUpdateTime > p.firstInstallTime; }
        catch (PackageManager.NameNotFoundException e) { throw new IllegalStateException(e); }
    }

    /** Looks for a new version twice a day, even when the app is closed. */
    static void schedule(Context c) {
        JobScheduler j = c.getSystemService(JobScheduler.class);
        if (j.getPendingJob(JOB) == null) j.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Job.class)).setPeriodic(12 * 3600000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    static boolean busy() { return state.equals("checking") || state.equals("getting") || state.equals("installing"); }

    /** Checks in the background when the app opens, at most once an hour, or at once when the reader asks. */
    static void look(Context c, boolean asked) {
        long age = System.currentTimeMillis() - saved(c).getLong("checked", 0);
        if (busy() || (!asked && age >= 0 && age < 3600000L)) return;
        set("checking", "");
        new Thread(() -> {
            try { check(c); set("", ""); }
            catch (IOException | JSONException | RuntimeException e) { set(asked ? "failed" : "", "Couldn't check for updates. Try again later."); }
        }).start();
    }

    static void check(Context c) throws IOException, JSONException {
        HttpURLConnection h = open(LATEST);
        h.setRequestProperty("Accept", "application/vnd.github+json");
        JSONObject o;
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) { all.write(b, 0, n); if (all.size() > 1000000) throw new IOException("too big"); }
            o = new JSONObject(all.toString("UTF-8"));
        } finally { h.disconnect(); }
        SharedPreferences.Editor e = saved(c).edit().putLong("checked", System.currentTimeMillis());
        JSONArray files = o.getJSONArray("assets");
        String body = o.isNull("body") ? "" : o.optString("body", "");
        // A release has copies of the same file under other names, so GitHub counts updates apart from new downloads.
        for (String end : new String[]{"/Update-WalesOffline.apk", "/WalesOffline.apk", ".apk"}) for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            String url = f.getString("browser_download_url");
            if (!url.startsWith(FILES) || !url.endsWith(end)) continue;
            e.putString("version", o.getString("tag_name").replaceFirst("^v", "")).putString("url", url).putString("digest", f.optString("digest", "")).putLong("size", f.optLong("size"))
                .putString("notes", body.substring(0, Math.min(body.length(), 4000))).apply();  // What changed, for the update question
            return;
        }
        e.apply();
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(20000);
        h.setRequestProperty("User-Agent", "WalesOffline");
        return h;
    }

    /** Downloads the new version, checks it, and hands it to Android to install. */
    static void install(Context c) {
        if (busy() || next(c).isEmpty()) return;
        percent = 0;
        set("getting", "");
        new Thread(() -> {
            File apk = new File(c.getCacheDir(), "update.apk");
            try {
                fetch(c, apk);
                PackageInfo p = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0), me = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                if (p == null || !c.getPackageName().equals(p.packageName) || p.getLongVersionCode() <= me.getLongVersionCode()) throw new IOException("not a newer copy of this app");
                set("installing", "");
                commit(c, apk);
            } catch (IOException | PackageManager.NameNotFoundException | java.security.NoSuchAlgorithmException | RuntimeException e) {
                android.util.Log.w("updater", "update failed", e);
                set("failed", "The update didn't download properly. Try again.");
            } finally { apk.delete(); }
        }).start();
    }

    private static void fetch(Context c, File to) throws IOException, java.security.NoSuchAlgorithmException {
        SharedPreferences s = saved(c);
        long size = s.getLong("size", 0), got = 0;
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        HttpURLConnection h = open(s.getString("url", ""));
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                sha.update(b, 0, n);
                got += n;
                if (got > 100000000) throw new IOException("too big");
                int pct = size > 0 ? (int) (got * 100 / size) : 0;
                if (pct >= percent + 5) { percent = pct; set("getting", ""); }
            }
        } finally { h.disconnect(); }
        StringBuilder x = new StringBuilder("sha256:");
        for (byte b : sha.digest()) x.append(String.format("%02x", b));
        String want = s.getString("digest", "");
        if (size > 0 && got != size || !want.isEmpty() && !want.equalsIgnoreCase(x.toString())) throw new IOException("the file does not match");
    }

    private static void commit(Context c, File apk) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);  // Android may still ask
        int id = installer.createSession(p);
        try (PackageInstaller.Session s = installer.openSession(id)) {
            try (OutputStream out = s.openWrite("app", 0, apk.length())) { Files.copy(apk.toPath(), out); s.fsync(out); }
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(RESULT).setClass(c, Result.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender());
        }
    }

    static void notify(Context c, String title, String text, boolean update) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, Welsh.t(c, "App updates"), NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, NewsActivity.class).setAction(update ? "update" : Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        m.notify(NOTE, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.update).setColor(0xffd90000).setContentTitle(title).setContentText(text).setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(c, update ? 1 : 2, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    public static class Job extends JobService {
        @Override public boolean onStartJob(JobParameters p) {
            new Thread(() -> {
                boolean again = false;
                try {
                    check(this);
                    String v = next(this);
                    if (!v.isEmpty() && !v.equals(saved(this).getString("told", "")) && getSystemService(NotificationManager.class).areNotificationsEnabled()) {
                        Updater.notify(this, Welsh.t(this, "WalesOffline {} is ready").replace("{}", v), Welsh.t(this, "Tap to update."), true);
                        saved(this).edit().putString("told", v).apply();
                    }
                } catch (IOException | JSONException | RuntimeException e) { again = true; }
                jobFinished(p, again);
            }).start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { return true; }
    }

    /** What Android says about the install, and a note once the new version is in place. */
    public static class Result extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) {
                schedule(c);
                Updater.notify(c, Welsh.t(c, "WalesOffline is up to date"), Welsh.t(c, "You now have version {}. Tap to open.").replace("{}", now(c)), false);
                return;
            }
            if (!RESULT.equals(i.getAction())) return;
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (ask != null) c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                set("", "");  // Android's own screen takes over
            } else if (s == PackageInstaller.STATUS_FAILURE_ABORTED) set("", "");
            else if (s != PackageInstaller.STATUS_SUCCESS) {
                android.util.Log.w("updater", "install " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
                set("failed", "Android couldn't install the update. Try again.");
            }
        }
    }
}
