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
import android.os.Build;
import android.text.SpannableString;
import android.text.style.StyleSpan;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;
import java.util.List;
import org.json.JSONObject;

/** A scrolling list of headlines on the home screen, with their photos, from the section chosen for that widget. They are read about every 30 minutes, and only while there is a widget. */
public class Widget extends AppWidgetProvider {
    static final int JOB = 2;
    private static final int STORIES = 20;
    private static final long EVERY = 30 * 60000L;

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
        for (String s : sections) for (JSONObject x : f.newest(s, STORIES)) photos.add(x.optString("img"));
        if (Photos.fetch(c, photos)) draw(c);
    }

    /** Draws what is saved. */
    static void draw(Context c) {
        int[] ids = ids(c);
        if (ids.length == 0) return;
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        SpannableString name = new SpannableString(Brand.name(c));
        name.setSpan(new StyleSpan(Typeface.BOLD), 0, 5, 0);  // As in NewsActivity.wordmark
        for (int id : ids) {
            String section = section(c, id);
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
            v.setTextViewText(R.id.name, name);
            v.setTextViewText(R.id.section, Welsh.t(c, section.isEmpty() ? Feeds.area(c) : section));
            v.setContentDescription(R.id.section, Welsh.t(c, section.isEmpty() ? Feeds.area(c) : section) + ". " + Welsh.t(c, "Show in this widget"));
            v.setOnClickPendingIntent(R.id.section, PendingIntent.getActivity(c, 14, WidgetChoice.open(c, id), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            v.setOnClickPendingIntent(R.id.bar, PendingIntent.getActivity(c, 10, new Intent(c, NewsActivity.class).setAction(Intent.ACTION_MAIN), PendingIntent.FLAG_IMMUTABLE));
            v.setTextViewText(R.id.none, Welsh.t(c, "Getting the headlines\u2026"));
            // Its address keeps one widget's list apart from another's.
            v.setRemoteAdapter(R.id.list, new Intent(c, Rows.class).setData(Uri.parse("walesfork://list/" + id)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id));
            v.setEmptyView(R.id.list, R.id.none);
            // Each row adds its own story to this. Android needs it changeable for that, and it can only open this app.
            v.setPendingIntentTemplate(R.id.list, PendingIntent.getActivity(c, 11, new Intent(Intent.ACTION_VIEW).setClass(c, NewsActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)));
            m.updateAppWidget(id, v);
        }
        m.notifyAppWidgetViewDataChanged(ids, R.id.list);
    }

    static void schedule(Context c) {
        JobScheduler j = c.getSystemService(JobScheduler.class);
        if (ids(c).length == 0) { j.cancel(JOB); return; }
        JobInfo now = j.getPendingJob(JOB);
        // Versions before 3.01 read once an hour, and Android keeps a job through an update.
        if (now == null || now.getIntervalMillis() != EVERY) j.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Job.class)).setPeriodic(EVERY).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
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

    /** Gives the home screen the rows of one widget's list. */
    public static class Rows extends RemoteViewsService {
        @Override public RemoteViewsFactory onGetViewFactory(Intent i) {
            Context c = getApplicationContext();
            int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
            return new RemoteViewsFactory() {
                private List<JSONObject> l = List.of();
                @Override public void onCreate() { }
                @Override public void onDestroy() { }
                @Override public void onDataSetChanged() { l = Feeds.of(c).newest(section(c, id), STORIES); }
                @Override public int getCount() { return l.size(); }
                @Override public RemoteViews getViewAt(int n) {
                    RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_row);
                    List<JSONObject> now = l;
                    if (n >= now.size()) return v;  // The list has just become shorter
                    JSONObject x = now.get(n);
                    v.setTextViewText(R.id.title, x.optString("title"));
                    android.graphics.Bitmap photo = Photos.saved(c, x.optString("img"));
                    v.setViewVisibility(R.id.photo, photo == null ? android.view.View.GONE : android.view.View.VISIBLE);
                    if (photo != null) v.setImageViewBitmap(R.id.photo, photo);
                    v.setOnClickFillInIntent(R.id.row, new Intent().setData(new Uri.Builder().scheme("walesfork").authority("open").appendQueryParameter("u", x.optString("link")).build()));
                    return v;
                }
                @Override public RemoteViews getLoadingView() { return new RemoteViews(c.getPackageName(), R.layout.widget_row); }
                @Override public int getViewTypeCount() { return 1; }
                @Override public long getItemId(int n) { return n; }
                @Override public boolean hasStableIds() { return false; }
            };
        }
    }
}
