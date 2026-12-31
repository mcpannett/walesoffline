package uk.walesoffline.app;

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
 * Headlines, summaries and picture addresses are saved on the phone. Articles are not.
 */
class Feeds {
    static final String SITE = "https://www.walesonline.co.uk";
    static final String[][] SECTIONS = {{"Headlines", "/"}, {"News", "/news/"}, {"Local", "/news/local-news/"}, {"Swansea", "/all-about/swansea"},
        {"Sport", "/sport/"}, {"Rugby", "/sport/rugby/"}, {"Football", "/sport/football/"}, {"What's On", "/whats-on/"}};
    static final long EVERY = 600, KEEP_DAYS = 3;
    static final int KEEP = 40;
    /** Shopping deals that What's On mixes in with real stories. */
    static final Pattern ADS = Pattern.compile("\u00a3[\\d.,]+ off|\\d+% off|\\b(deals?|discounts?|voucher|promo code|shoppers|reduced to|slashe[sd]|bargain|on sale|exclusive code)\\b", Pattern.CASE_INSENSITIVE);

    private final File store;
    private JSONObject sections = new JSONObject(), checked = new JSONObject();
    private final Map<String, Long> tried = new HashMap<>();
    private final List<String> failed = new ArrayList<>();
    private final Object net = new Object();
    /** Sections opened from a red label, by their path. Kept only while the app is open. */
    private final Map<String, JSONArray> more = new HashMap<>();
    private final Map<String, Long> moreChecked = new HashMap<>();

    Feeds(File dir) {
        store = new File(dir, "headlines.json");
        try {
            JSONObject o = new JSONObject(new String(Files.readAllBytes(store.toPath()), StandardCharsets.UTF_8));
            sections = o.getJSONObject("sections");
            checked = o.getJSONObject("checked");
        } catch (IOException | JSONException e) { sections = new JSONObject(); checked = new JSONObject(); }
        try { for (String[] s : SECTIONS) if (!sections.has(s[0])) sections.put(s[0], new JSONArray()); }
        catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** The whole saved list as JSON, after reading the open section's feed if it is old. */
    String get(String name, boolean quick, boolean pulled) {
        boolean label = name.matches("(/[a-z0-9-]+){1,4}/");
        for (String[] s : label ? new String[][]{{name, name}} : SECTIONS) if (s[0].equals(name) && !quick) synchronized (net) {
            long now = System.currentTimeMillis() / 1000, last = tried.containsKey(name) ? tried.get(name) : checked.optLong(name);
            if (now - last < (pulled ? 15 : failed.contains(name) ? 30 : EVERY) && now >= last) break;
            tried.put(name, now);
            try {
                JSONArray fresh = read(s[0], s[1]);
                if (label) synchronized (this) {
                    more.put(name, merge(fresh, more.containsKey(name) ? more.get(name) : new JSONArray(), now));
                    moreChecked.put(name, now);
                    failed.remove(name);
                } else synchronized (this) {
                    sections.put(name, merge(fresh, sections.getJSONArray(name), now));
                    checked.put(name, now);
                    failed.remove(name);
                    Files.write(store.toPath(), new JSONObject().put("sections", sections).put("checked", checked).toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException | JSONException | XmlPullParserException | RuntimeException e) {
                android.util.Log.w("feeds", name + " failed", e);
                synchronized (this) { if (!failed.contains(name)) failed.add(name); }
            }
        }
        synchronized (this) {
            try { return new JSONObject().put("sections", sections).put("checked", checked).put("failed", new JSONArray(failed)).putOpt("more", more.get(name)).putOpt("moreAt", moreChecked.get(name)).toString(); }
            catch (JSONException e) { throw new IllegalStateException(e); }
        }
    }

    private static JSONArray read(String name, String path) throws IOException, XmlPullParserException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(SITE + path + "?service=rss").openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; private-feed-reader/1.0)");
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) { all.write(b, 0, n); if (all.size() > 3000000) throw new IOException("feed too big"); }
        } finally { c.disconnect(); }
        return parse(name, new ByteArrayInputStream(all.toByteArray()));
    }

    static JSONArray parse(String name, InputStream in) throws IOException, XmlPullParserException, JSONException {
        XmlPullParser x = Xml.newPullParser();
        x.setInput(in, null);
        SimpleDateFormat when = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH);
        JSONArray found = new JSONArray();
        Map<String, String> item = null;
        for (int e = x.getEventType(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
            String tag = x.getName();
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
        if (found.length() == 0) throw new IOException("the feed had no stories");
        return found;
    }

    /** New stories first, plus the last few days' saved ones. */
    static JSONArray merge(JSONArray fresh, JSONArray old, long now) throws JSONException {
        Map<String, JSONObject> m = new HashMap<>();
        for (int i = 0; i < old.length(); i++) if (old.getJSONObject(i).getLong("time") > now - KEEP_DAYS * 86400) m.put(old.getJSONObject(i).getString("link"), old.getJSONObject(i));
        for (int i = 0; i < fresh.length(); i++) m.put(fresh.getJSONObject(i).getString("link"), fresh.getJSONObject(i));
        List<JSONObject> l = new ArrayList<>(m.values());
        l.sort((a, b) -> Long.compare(b.optLong("time"), a.optLong("time")));
        return new JSONArray(l.subList(0, Math.min(KEEP, l.size())));
    }

    private static String clean(String s) { return s == null ? "" : Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString().replace('\ufffc', ' ').replaceAll("\\s+", " ").trim(); }
}
