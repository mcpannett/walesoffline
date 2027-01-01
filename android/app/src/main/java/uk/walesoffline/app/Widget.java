package uk.walesoffline.app;

import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.RemoteViews;
import java.util.List;
import org.json.JSONObject;

/** Up to three headlines on the home screen, with their photos, from the section chosen for that widget. They are read about once an hour, and only while there is a widget. */
public class Widget extends AppWidgetProvider {
    static final int JOB = 2;
    private static final int[] ROW = {R.id.row1, R.id.row2, R.id.row3}, LINE = {0, R.id.line2, R.id.line3}, TITLE = {R.id.title1, R.id.title2, R.id.title3}, PHOTO = {R.id.photo1, R.id.photo2, R.id.photo3};

    private static int[] ids(Context c) { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, Widget.class)); }

    /** The section a widget shows. "" is the reader's own area, which follows the app's settings. */
    static String section(Context c, int id) { String s = c.getSharedPreferences("widget", 0).getString("s" + id, ""); return Feeds.choices().contains(s) ? s : ""; }
    static void section(Context c, int id, String s) { c.getSharedPreferences("widget", 0).edit().putString("s" + id, s).apply(); }

    /** Reads the chosen sections and the photos of the stories on show. Never call this on the main thread. */
    private static synchronized void fetch(Context c) {
        Feeds f = Feeds.of(c);
        java.util.Set<String> sections = new java.util.LinkedHashSet<>();
        for (int id : ids(c)) sections.add(section(c, id));
        for (String s : sections) f.refreshFor(s);
        draw(c);  // The words first
        java.util.Set<String> photos = new java.util.LinkedHashSet<>();
        for (String s : sections) for (JSONObject x : f.newest(s, ROW.length)) photos.add(x.optString("img"));
        if (Photos.fetch(c, photos)) draw(c);
    }

    /** Draws what is saved. */
    static void draw(Context c) {
        int[] ids = ids(c);
        if (ids.length == 0) return;
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        Feeds f = Feeds.of(c);
        SpannableString name = new SpannableString(Brand.name(c));
        name.setSpan(new StyleSpan(Typeface.BOLD), 0, 5, 0);  // As in NewsActivity.wordmark
        for (int id : ids) {
            String section = section(c, id);
            List<JSONObject> l = f.newest(section, ROW.length);
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
            v.setTextViewText(R.id.name, name);
            v.setTextViewText(R.id.section, Welsh.t(c, section.isEmpty() ? Feeds.area(c) : section));
            v.setContentDescription(R.id.section, Welsh.t(c, section.isEmpty() ? Feeds.area(c) : section) + ". " + Welsh.t(c, "Show in this widget"));
            v.setOnClickPendingIntent(R.id.section, PendingIntent.getActivity(c, 14, WidgetChoice.open(c, id), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            v.setOnClickPendingIntent(R.id.bar, PendingIntent.getActivity(c, 10, new Intent(c, NewsActivity.class).setAction(Intent.ACTION_MAIN), PendingIntent.FLAG_IMMUTABLE));
            v.setTextViewText(R.id.none, Welsh.t(c, "Getting the headlines\u2026"));
            v.setViewVisibility(R.id.none, l.isEmpty() ? View.VISIBLE : View.GONE);
            // A short widget has room for fewer. The height given is the phone held upright.
            int high = m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 999), fits = Math.max(1, Math.min(ROW.length, (high - 44) / 52));
            for (int i = 0; i < ROW.length; i++) {
                boolean on = i < l.size() && i < fits;
                v.setViewVisibility(ROW[i], on ? View.VISIBLE : View.GONE);
                if (LINE[i] != 0) v.setViewVisibility(LINE[i], on ? View.VISIBLE : View.GONE);
                if (!on) continue;
                v.setTextViewText(TITLE[i], l.get(i).optString("title"));
                android.graphics.Bitmap photo = Photos.saved(c, l.get(i).optString("img"));
                v.setViewVisibility(PHOTO[i], photo == null ? View.GONE : View.VISIBLE);
                if (photo != null) v.setImageViewBitmap(PHOTO[i], photo);
                Uri u = new Uri.Builder().scheme("walesfork").authority("open").appendQueryParameter("u", l.get(i).optString("link")).build();
                v.setOnClickPendingIntent(ROW[i], PendingIntent.getActivity(c, 11 + i, new Intent(Intent.ACTION_VIEW, u, c, NewsActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            }
            m.updateAppWidget(id, v);
        }
    }

    static void schedule(Context c) {
        JobScheduler j = c.getSystemService(JobScheduler.class);
        if (ids(c).length == 0) { j.cancel(JOB); return; }
        if (j.getPendingJob(JOB) == null) j.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Job.class)).setPeriodic(3600000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    /** Reads the headlines again, for a new area or another section. */
    static void refresh(Context c) {
        Context app = c.getApplicationContext();
        if (ids(app).length > 0) new Thread(() -> { draw(app); fetch(app); }).start();
    }

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        schedule(c);
        PendingResult r = goAsync();
        new Thread(() -> {
            try { draw(c); fetch(c); }
            catch (RuntimeException e) { android.util.Log.w("widget", "failed", e); }
            finally { r.finish(); }
        }).start();
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle b) { draw(c); }
    @Override public void onDeleted(Context c, int[] gone) { for (int id : gone) c.getSharedPreferences("widget", 0).edit().remove("s" + id).apply(); }
    @Override public void onDisabled(Context c) { schedule(c); }

    public static class Job extends JobService {
        @Override public boolean onStartJob(JobParameters p) {
            new Thread(() -> {
                try { fetch(this); }
                catch (RuntimeException e) { android.util.Log.w("widget", "failed", e); }
                jobFinished(p, false);
            }).start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { return false; }
    }
}
