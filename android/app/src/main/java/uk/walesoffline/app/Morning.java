package uk.walesoffline.app;

import android.app.AlarmManager;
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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** One notification a day with five headlines, at the time the reader chose. Off until the reader turns it on. */
class Morning {
    static final String CHANNEL = "morning", RING = "uk.walesoffline.app.MORNING";
    static final int JOB = 3, NOTE = 2, STORIES = 5;

    private static SharedPreferences saved(Context c) { return c.getSharedPreferences("morning", 0); }
    static boolean on(Context c) { return saved(c).getBoolean("on", false); }
    /** Minutes after midnight. */
    static int time(Context c) { return saved(c).getInt("time", 7 * 60 + 30); }

    static void on(Context c, boolean on) { saved(c).edit().putBoolean("on", on).apply(); schedule(c); }
    static void time(Context c, int minutes) { saved(c).edit().putInt("time", minutes).apply(); schedule(c); }

    /** Whether Android would show it. */
    static boolean allowed(Context c) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        NotificationChannel ch = m.getNotificationChannel(CHANNEL);
        return m.areNotificationsEnabled() && (ch == null || ch.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    static ZonedDateTime next(ZonedDateTime now, int minutes, boolean doneToday) {
        LocalTime at = LocalTime.of(minutes / 60, minutes % 60);
        ZonedDateTime t = now.toLocalDate().atTime(at).atZone(now.getZone());
        return t.isAfter(now) && !doneToday ? t : now.toLocalDate().plusDays(1).atTime(at).atZone(now.getZone());
    }

    /** Sets the next alarm, or clears it. Android may be a few minutes late with it, which saves battery. */
    static void schedule(Context c) {
        PendingIntent p = PendingIntent.getBroadcast(c, 0, new Intent(c, Alarm.class).setAction(RING), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmManager a = c.getSystemService(AlarmManager.class);
        a.cancel(p);
        if (!on(c)) { c.getSystemService(JobScheduler.class).cancel(JOB); return; }
        a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(ZonedDateTime.now(), time(c), sentToday(c)).toInstant().toEpochMilli(), p);
    }

    private static boolean sentToday(Context c) { return LocalDate.now().toString().equals(saved(c).getString("sent", "")); }

    /** Reads the headlines and shows them. False if they could not be read. */
    static synchronized boolean send(Context c) {
        if (!on(c) || sentToday(c)) return true;
        Feeds f = Feeds.of(c);
        if (!f.refreshTop()) return false;
        List<JSONObject> l = f.top(STORIES);
        if (l.isEmpty()) return false;
        show(c, l);
        saved(c).edit().putString("sent", LocalDate.now().toString()).apply();
        return true;
    }

    private static void show(Context c, List<JSONObject> l) {
        StringBuilder all = new StringBuilder();
        for (JSONObject x : l) all.append(all.length() > 0 ? "\n" : "").append("\u2022 ").append(x.optString("title"));
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, Welsh.t(c, "Morning round-up"), NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, NewsActivity.class).setAction("roundup").putExtra("stories", new JSONArray(l).toString()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        m.notify(NOTE, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.news).setColor(0xffd90000).setContentTitle(Welsh.t(c, "Your morning round-up")).setContentText(l.get(0).optString("title"))
            .setStyle(new Notification.BigTextStyle().bigText(all)).setAutoCancel(true).setGroup(CHANNEL).setCategory(Notification.CATEGORY_RECOMMENDATION)
            .setContentIntent(PendingIntent.getActivity(c, 3, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    /** The daily alarm. Alarms are lost when the phone restarts or its clock changes, so those set it again. */
    public static class Alarm extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (!RING.equals(i.getAction())) { schedule(c); return; }
            PendingResult r = goAsync();
            new Thread(() -> {
                try {
                    // No connection yet: try once more as soon as there is one.
                    if (!send(c)) c.getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(JOB, new ComponentName(c, Later.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(30000).build());
                } catch (RuntimeException e) { android.util.Log.w("morning", "failed", e); }
                finally { schedule(c); r.finish(); }
            }).start();
        }
    }

    public static class Later extends JobService {
        @Override public boolean onStartJob(JobParameters p) {
            new Thread(() -> {
                boolean again = false;
                // By the afternoon it is no longer a morning round-up.
                int late = LocalTime.now(ZoneId.systemDefault()).toSecondOfDay() / 60 - time(this);
                try { again = late >= 0 && late < 240 && !send(this); }
                catch (RuntimeException e) { android.util.Log.w("morning", "failed", e); }
                jobFinished(p, again);
            }).start();
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { return true; }
    }
}
