package uk.walesoffline.app;

import android.content.Context;
import android.text.Html;
import android.util.Xml;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/**
 * Headlines from WalesOnline's published RSS feeds. A feed is read only when its section is open, at most every 10 minutes, or when the reader pulls down to refresh.
 * The morning round-up and the home screen widget also read two of them while the app is closed, if the reader uses those.
 * Headlines, summaries and picture addresses are saved on the phone. Articles are not.
 */
class Feeds {
    static final String SITE = "https://www.walesonline.co.uk";
    /** The reader's own area comes second: see names(). */
    private static final String[][] SECTIONS = {{"Headlines", "/"}, {"News", "/news/"}, {"Local", "/news/local-news/"},
        {"Sport", "/sport/"}, {"Rugby", "/sport/rugby/"}, {"Football", "/sport/football/"}, {"What's On", "/whats-on/"}};
    /** The 22 council areas. Each has its own feed, named after it. */
    static final List<String> AREAS = List.of("Anglesey", "Blaenau Gwent", "Bridgend", "Caerphilly", "Cardiff", "Carmarthenshire", "Ceredigion", "Conwy", "Denbighshire", "Flintshire", "Gwynedd",
        "Merthyr Tydfil", "Monmouthshire", "Neath Port Talbot", "Newport", "Pembrokeshire", "Powys", "Rhondda Cynon Taf", "Swansea", "Torfaen", "Vale of Glamorgan", "Wrexham");
    static final long EVERY = 600;
    static final int KEEP_DAYS = 3, KEEP = 40, FEW = 10;
    /** Shopping deals that What's On mixes in with real stories. */
    static final Pattern ADS = Pattern.compile("\u00a3[\\d.,]+ off|\\d+% off|\\b(deals?|discounts?|voucher|promo code|shoppers|reduced to|slashe[sd]|bargain|on sale|exclusive code)\\b", Pattern.CASE_INSENSITIVE);

    private static Feeds one;
    private final Context app;
    private final File store;
    private JSONObject sections = new JSONObject(), checked = new JSONObject();
    private final Map<String, Long> tried = new HashMap<>();
    private final List<String> failed = new ArrayList<>();
    private final Object net = new Object();
    /** Sections opened from a red label, by their path. Kept only while the app is open. */
    private final Map<String, JSONArray> more = new HashMap<>();
    private final Map<String, Long> moreChecked = new HashMap<>();

    /** One for the whole app, so the page, the round-up and the widget share what was read. */
    static synchronized Feeds of(Context c) { if (one == null) one = new Feeds(c.getApplicationContext()); return one; }

    private Feeds(Context c) {
        app = c;
        store = new File(c.getFilesDir(), "headlines.json");
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(store.toPath()), StandardCharsets.UTF_8));
            sections = o.getJSONObject("sections");
            checked = o.getJSONObject("checked");
        } catch (IOException | JSONException e) { sections = new JSONObject(); checked = new JSONObject(); }
    }

    /** Swansea until the reader has chosen, as it had the tab up to version 2.9. */
    static String area(Context c) { String a = c.getSharedPreferences("area", 0).getString("name", ""); return AREAS.contains(a) ? a : "Swansea"; }
    static void area(Context c, String name) { if (AREAS.contains(name)) c.getSharedPreferences("area", 0).edit().putString("name", name).apply(); }

    /** The tabs in order, with the path of each one's feed. */
    private List<String[]> names() {
        List<String[]> l = new ArrayList<>(List.of(SECTIONS));
        String a = area(app);
        l.add(1, new String[]{a, "/all-about/" + a.toLowerCase(Locale.ROOT).replace(' ', '-')});
        return l;
    }

    /** What is saved for the tabs now shown, in their order. */
    private JSONObject tabs(JSONObject from, Object none) throws JSONException {
        JSONObject o = new JSONObject();
        for (String[] s : names()) { Object v = from.opt(s[0]); if (v != null || none != null) o.put(s[0], v != null ? v : new JSONArray()); }
        return o;
    }

    private synchronized JSONArray saved(String name) { JSONArray l = sections.optJSONArray(name); return l == null ? new JSONArray() : l; }

    /** When a tab's feed was last read, in seconds, or 0. */
    synchronized long readAt(String name) { return checked.optLong(name); }

    /** Reads one feed if it is old. Says whether what is saved is now up to date. */
    private boolean refresh(String name, String path, boolean pulled) {
        boolean label = name.startsWith("/"), mine = name.equals(area(app));
        synchronized (net) {
            long now = System.currentTimeMillis() / 1000, last;
            synchronized (this) {
                last = tried.containsKey(name) ? tried.get(name) : checked.optLong(name);
                if (now - last < (pulled ? 15 : failed.contains(name) ? 30 : EVERY) && now >= last) return !failed.contains(name);
                tried.put(name, now);
            }
            try {
                JSONArray fresh = read(name, path, mine);
                synchronized (this) {
                    if (label) {
                        more.put(name, merge(fresh, more.containsKey(name) ? more.get(name) : new JSONArray(), now, KEEP_DAYS));
                        moreChecked.put(name, now);
                    } else {
                        sections.put(name, merge(fresh, saved(name), now, mine ? 14 : KEEP_DAYS));
                        checked.put(name, now);
                        Files.write(store.toPath(), new JSONObject().put("sections", tabs(sections, "")).put("checked", tabs(checked, null)).toString().getBytes(StandardCharsets.UTF_8));
                    }
                    failed.remove(name);
                }
                return true;
            } catch (IOException | JSONException | XmlPullParserException | RuntimeException e) {
                android.util.Log.w("feeds", name + " failed", e);
                synchronized (this) { if (!failed.contains(name)) failed.add(name); }
                return false;
            }
        }
    }

    private boolean refresh(String name) { for (String[] s : names()) if (s[0].equals(name)) return refresh(s[0], s[1], false); return false; }

    /** The whole saved list as JSON, after reading the open section's feed if it is old. */
    String get(String name, boolean quick, boolean pulled) {
        if (!quick && name.matches("(/[a-z0-9-]+){1,4}/")) refresh(name, name, pulled);
        else if (!quick) for (String[] s : names()) if (s[0].equals(name)) {
            refresh(name, s[1], pulled);
            if (name.equals(area(app)) && saved(name).length() < FEW) refresh("Local");  // The page fills a quiet area up with these
        }
        synchronized (this) {
            try { return new JSONObject().put("sections", tabs(sections, "")).put("checked", tabs(checked, null)).put("area", area(app)).put("failed", new JSONArray(failed)).putOpt("more", more.get(name)).putOpt("moreAt", moreChecked.get(name)).toString(); }
            catch (JSONException e) { throw new IllegalStateException(e); }
        }
    }

    /** Reads the two feeds top() picks from. Never call this on the main thread. */
    boolean refreshTop() { boolean a = refresh(area(app)), b = refresh("News"); return a && b; }

    /** The newest stories for the round-up and the widget: up to two from the reader's area, then news from across Wales, then any news. */
    List<JSONObject> top(int n) {
        long now = System.currentTimeMillis() / 1000;
        Map<String, JSONObject> l = new java.util.LinkedHashMap<>();
        pick(l, saved(area(app)), Math.min(2, n), now - 2 * 86400, "");
        pick(l, saved("News"), n, now - 86400, "/news/wales-news/");
        pick(l, saved("News"), n, now - 86400, "");
        pick(l, saved("News"), n, 0, "");
        return new ArrayList<>(l.values());
    }

    /** The sections a widget can show, in the order of the tabs. The reader's own area is "". */
    static List<String> choices() {
        List<String> l = new ArrayList<>(List.of(""));
        for (String[] s : SECTIONS) l.add(s[0]);
        return l;
    }

    /** Reads what one widget needs, if it is old. Never call this on the main thread. */
    void refreshFor(String section) { if (section.isEmpty()) refreshTop(); else refresh(section); }

    /** The newest stories of one section. A quiet area is filled up with news from across Wales. */
    List<JSONObject> newest(String section, int n) {
        Map<String, JSONObject> l = new java.util.LinkedHashMap<>();
        pick(l, saved(section.isEmpty() ? area(app) : section), n, section.isEmpty() ? System.currentTimeMillis() / 1000 - 2 * 86400 : 0, "");
        if (section.isEmpty()) for (JSONObject x : top(n)) if (l.size() < n) l.putIfAbsent(x.optString("link"), x);
        return new ArrayList<>(l.values());
    }

    private static void pick(Map<String, JSONObject> to, JSONArray from, int upTo, long since, String path) {
        for (int i = 0; i < from.length() && to.size() < upTo; i++) {
            JSONObject x = from.optJSONObject(i);
            String link = x == null ? "" : x.optString("link");
            if (link.isEmpty() || x.optLong("time") < since || !link.startsWith(SITE + path) || link.contains("/gallery/") || ADS.matcher(x.optString("title")).find()) continue;
            to.putIfAbsent(link, x);
        }
    }

    private static JSONArray read(String name, String path, boolean mayBeEmpty) throws IOException, XmlPullParserException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(SITE + path + "?service=rss").openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; private-feed-reader/1.0)");
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) { all.write(b, 0, n); if (all.size() > 3000000) throw new IOException("feed too big"); }
        } finally { c.disconnect(); }
        return parse(name, new ByteArrayInputStream(all.toByteArray()), mayBeEmpty);
    }

    static JSONArray parse(String name, InputStream in, boolean mayBeEmpty) throws IOException, XmlPullParserException, JSONException {
        XmlPullParser x = Xml.newPullParser();
        x.setInput(in, null);
        SimpleDateFormat when = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH);
        JSONArray found = new JSONArray();
        Map<String, String> item = null;
        boolean feed = false;
        for (int e = x.getEventType(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
            String tag = x.getName();
            if (e == XmlPullParser.START_TAG && "channel".equals(tag)) feed = true;
            if (e == XmlPullParser.START_TAG && "item".equals(tag)) item = new HashMap<>();
            else if (e == XmlPullParser.START_TAG && item != null) {
                if ("enclosure".equals(tag)) item.put("img", String.valueOf(x.getAttributeValue(null, "url")));
                else if (tag.matches("title|link|description|category|pubDate") && !item.containsKey(tag)) item.put(tag, x.nextText());
            } else if (e == XmlPullParser.END_TAG && "item".equals(tag) && item != null) {
                String link = item.getOrDefault("link", "").trim(), title = clean(item.get("title")), summary = clean(item.get("description")), cat = clean(item.get("category")), img = item.getOrDefault("img", "");
                java.util.Date d = when.parse(item.getOrDefault("pubDate", "").trim(), new java.text.ParsePosition(0));
                item = null;
                if (d == null || title.isEmpty() || !link.startsWith(SITE + "/") || (name.equals("What's On") && ADS.matcher(title + " " + summary).find())) continue;
                found.put(new JSONObject().put("link", link).put("title", title).put("summary", summary).put("cat", cat.isEmpty() && !name.startsWith("/") ? name : cat)
                    .put("img", img.startsWith("https://") ? img : "").put("time", d.getTime() / 1000));
            }
        }
        if (found.length() == 0 && !(feed && mayBeEmpty)) throw new IOException("the feed had no stories");
        return found;
    }

    /** New stories first, plus the last few days' saved ones. */
    static JSONArray merge(JSONArray fresh, JSONArray old, long now, int days) throws JSONException {
        Map<String, JSONObject> m = new HashMap<>();
        for (int i = 0; i < old.length(); i++) if (old.getJSONObject(i).getLong("time") > now - days * 86400L) m.put(old.getJSONObject(i).getString("link"), old.getJSONObject(i));
        for (int i = 0; i < fresh.length(); i++) m.put(fresh.getJSONObject(i).getString("link"), fresh.getJSONObject(i));
        List<JSONObject> l = new ArrayList<>(m.values());
        l.sort((a, b) -> Long.compare(b.optLong("time"), a.optLong("time")));
        return new JSONArray(l.subList(0, Math.min(KEEP, l.size())));
    }

    private static String clean(String s) { return s == null ? "" : Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().replace('\ufffc', ' ').replaceAll("\\s+", " ").trim(); }
}
