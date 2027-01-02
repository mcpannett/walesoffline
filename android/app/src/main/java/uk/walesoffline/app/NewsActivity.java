package uk.walesoffline.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import org.json.JSONObject;

/**
 * The news list, and one story at a time that the reader tapped, shown as a clean article with its own photos.
 * The real page loads behind it as in any browser. If it needs the reader (a "not a robot" check) or can't be read,
 * the page itself comes to the front. The app never opens a story by itself, and saves none.
 */
public class NewsActivity extends Activity {
    static final String HOME_HOST = "appassets.androidplatform.net", HOME = "https://" + HOME_HOST + "/",  // Our own page, inside the app
         NEWS = "www.walesonline.co.uk";
    static final String NEWS_LINKS = "www.walesonline.co.uk", STORY = ".*-\\d{5,}/?";
    WebView home, story;
    LinearLayout storyBox;
    TextView hint, wordmark;
    Button copy;
    ClipboardManager clip;
    static final int RED = 0xffd90000;
    boolean homeReady, waiting, shown;
    String pending;
    int reads, opened;
    boolean front;
    int lastChars;
    String reader;
    PhoneAi ai;
    Welsh welsh;
    Feeds feeds;
    boolean asking, wantsUpdate, stepsNext;
    static boolean rebrand, toSettings;  // Reopening itself for a new name or logo
    final Runnable tell = this::tellPage;
    final ClipboardManager.OnPrimaryClipChangedListener copied = this::takeCopy;
    Uri current;  // The story on screen
    boolean again;  // Reloading it, with the old copy still showing
    Uri later;  // A story asked for before the news page was ready
    boolean fromLink;  // Opened from another app, so Back returns there
    long began;
    int same;

    /** Settings keep the file name they had when this class was called MainActivity, up to version 2.7. */
    @Override public android.content.SharedPreferences getPreferences(int mode) { return getSharedPreferences("uk.walesoffline.app.MainActivity", mode); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        clip = getSystemService(ClipboardManager.class);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(night() ? 0xff121212 : 0xffffffff);
        home = new WebView(this);
        home.setVerticalScrollBarEnabled(false);
        home.setBackgroundColor(0);  // No white or black flash while it loads
        setUp(home);
        feeds = Feeds.of(this);
        home.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (HOME_HOST.equals(r.getUrl().getHost())) return false;
                if ("walesai".equals(r.getUrl().getScheme())) { fromPage(r.getUrl()); return true; }
                fromLink = false;
                openStory(r.getUrl());
                return true;
            }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return HOME_HOST.equals(r.getUrl().getHost()) ? ownPage(r.getUrl()) : null;
            }
            @Override public void onPageStarted(WebView v, String u, Bitmap i) { homeReady = false; }
            @Override public void onPageFinished(WebView v, String u) {
                homeReady = true;
                if (homeReady && later != null) { Uri u2 = later; later = null; home.evaluateJavascript("openArticle(" + JSONObject.quote(u2.toString()) + ")", null); }
                home.evaluateJavascript("if(!set.get('theme','')){set.put('theme','" + getPreferences(0).getString("theme", "phone") + "');paint()}", null);  // Kept from version 2.1
                tellPage();
                offers();
                flush();
                showRound();
            }
        });
        // Added after the story below, so the real page loads out of sight behind it.

        storyBox = column();
        storyBox.addView(header(v -> onBackPressed()));
        story = new WebView(this);
        setUp(story);
        story.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return r.isForMainFrame() && !isNews(r.getUrl()); }
            @Override public android.webkit.WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (whole || r.isForMainFrame() || needed(r.getUrl())) return null;
                skipped = true;
                return new android.webkit.WebResourceResponse("text/plain", "utf-8", 204, "No Content", java.util.Map.of("Access-Control-Allow-Origin", "*"), new java.io.ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView v, String u, Bitmap i) { ready(false, shown ? "Page reloaded. Selecting again…" : "Opening story…"); }
            @Override public void onPageFinished(WebView v, String u) {
                if (!isNews(Uri.parse(u))) return;
                if (front) select(u, 300);
            }
            @Override public void onPageCommitVisible(WebView v, String u) { if (front) select(u, 1200); }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame() && storyBox.getVisibility() == View.VISIBLE) v.post(() -> { if (again) { notRefreshed(); return; } reads = 999; bringUp("Couldn't open this story. Go back and try again."); });
            }
        });
        storyBox.addView(story, new LinearLayout.LayoutParams(-1, 0, 1));
        hint = label("");
        storyBox.addView(hint);
        copy = button("Copy story", v -> copyStory());
        storyBox.addView(copy, barParams());
        storyBox.setVisibility(View.GONE);
        root.addView(storyBox);
        root.addView(home);
        reader = "(function(){if(window.oldPage)return '';try{" + asset("Readability.js") + "\n" + asset("reader.js") + "\nreturn readStory()}catch(e){return ''}})()";
        setContentView(root);
        ai = new PhoneAi(this, this::aiChanged);
        ai.check();
        welsh = new Welsh(this::tellPage);
        if ("cy".equals(Welsh.lang(this))) welsh.prepare();
        Updater.changed = tell;
        Updater.schedule(this);
        Updater.look(this, false);
        Morning.schedule(this);
        Widget.schedule(this);
        // The copy button in Android's own text menu works too.
        clip.addPrimaryClipChangedListener(copied);
        home.loadUrl(toSettings ? HOME + "#settings" : HOME);
        toSettings = false;
        if (b == null) handle(getIntent());
        if (rebrand) { rebrand = false; Brand.show(this); }
    }

    void setUp(WebView w) {
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(false);
        s.setGeolocationEnabled(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false);
        w.setFocusableInTouchMode(true);
    }

    /** Files of our own page come from the app; its headline list comes from Feeds. Runs off the main thread. */
    android.webkit.WebResourceResponse ownPage(Uri u) {
        String path = u.getPath() == null || u.getPath().equals("/") ? "/index.html" : u.getPath();
        java.util.Map<String, String> h = new java.util.HashMap<>();
        h.put("Content-Security-Policy", "default-src 'self'; img-src 'self' https:; base-uri 'none'");
        h.put("Cache-Control", "no-store");
        try {
            String kind = path.endsWith(".html") ? "text/html" : path.endsWith(".js") ? "text/javascript" : path.endsWith(".css") ? "text/css" : path.endsWith(".json") ? "application/json" : path.endsWith(".png") ? "image/png" : "font/woff2";
            java.io.InputStream in;
            if (path.equals("/api/items")) {
                kind = "application/json";
                in = new java.io.ByteArrayInputStream(feeds.get(u.getQueryParameter("s"), u.getQueryParameter("quick") != null, u.getQueryParameter("pulled") != null).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } else if (path.equals("/api/tr")) {
                kind = "text/plain";
                in = new java.io.ByteArrayInputStream(welsh.translate(String.valueOf(u.getQueryParameter("t"))).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            } else if (path.matches("/[a-z0-9/-]+\\.(html|js|css|json|png|woff2)|/fonts/[a-z0-9-]+\\.woff2")) in = getAssets().open("page" + path);
            else throw new java.io.FileNotFoundException(path);
            return new android.webkit.WebResourceResponse(kind, kind.startsWith("font") || kind.startsWith("image") ? null : "utf-8", 200, "OK", h, in);
        } catch (java.io.IOException e) {
            return new android.webkit.WebResourceResponse("text/plain", "utf-8", 404, "Not found", h, new java.io.ByteArrayInputStream(new byte[0]));
        }
    }

    static boolean isNews(Uri u) { return u != null && "https".equals(u.getScheme()) && NEWS.equals(u.getHost()) && u.getPort() == -1; }

    volatile boolean whole, skipped;  // Load everything on the story's page; something on it was left out

    /** What a hidden story page needs besides itself: the site's check for robots, and the live scores. The rest is adverts, trackers and the page's own menus. */
    static boolean needed(Uri u) {
        String host = String.valueOf(u.getHost()), path = String.valueOf(u.getPath());
        if (NEWS.equals(host)) return !path.contains("/_next/");
        return host.endsWith(".awswaf.com") || host.equals("cdn.tickaroo.com") && path.startsWith("/api/v6/ticker/");
    }

    void openStory(Uri u) { openStory(u, false); }

    void openStory(Uri u, boolean reload) {
        if (!isNews(u)) return;
        current = u;
        again = reload;
        waiting = shown = front = whole = skipped = false;
        reads = lastChars = same = 0;
        began = SystemClock.uptimeMillis();
        story.getSettings().setBlockNetworkImage(true);  // Hidden page: only its words and photo addresses are needed
        home.bringToFront();
        if (reload) { }  // The copy on screen stays until the new one is ready
        else if (homeReady) home.evaluateJavascript("openArticle(" + JSONObject.quote(u.toString()) + ")", null);
        else later = u;  // The story loads meanwhile
        ready(false, "Opening story…");
        int me = ++opened;
        story.postDelayed(() -> read(me), 250);
        storyBox.setVisibility(View.VISIBLE);
        story.evaluateJavascript("window.oldPage=1", null);  // So a story still on screen is never read as the new one
        story.loadUrl(u.toString(), reload ? java.util.Map.of("Cache-Control", "no-cache") : java.util.Map.of());
    }

    /** Reads the open page a few times a second until the article is complete, then shows it and shuts the page. */
    void read(int me) {
        if (me != opened || storyBox.getVisibility() != View.VISIBLE) return;
        reads++;
        long age = SystemClock.uptimeMillis() - began;
        if (!homeReady && age < 13000) { again(me); return; }
        home.evaluateJavascript("mode", m -> {
            if (me != opened) return;
            if (!front && homeReady && !"\"article\"".equals(m)) { closeStory(); return; }  // the reader went back
            if (!isNews(Uri.parse(String.valueOf(story.getUrl())))) { again(me); return; }
            story.evaluateJavascript("window.oldPage?'loading':document.readyState", state -> {
              if (me != opened) return;
              // Reading takes the phone a moment, so wait for the whole page, unless it is slow to end.
              if ("\"loading\"".equals(state) && age < 3000) { again(me); return; }
              story.evaluateJavascript(reader, r -> {
                if (me != opened) return;
                try {
                    String text = new org.json.JSONArray("[" + r + "]").getString(0);
                    JSONObject o = text.isEmpty() ? new JSONObject() : new JSONObject(text);
                    int n = o.optInt("chars");
                    if (o.optBoolean("check")) bringUp("Finish the check above. Your story opens after it.");
                    else if (n >= 400 && homeReady && (!"\"loading\"".equals(state) || same >= 10)) { showClean(o); return; }
                    same = n > 0 && n == lastChars ? same + 1 : 0;
                    lastChars = n;
                } catch (org.json.JSONException e) { lastChars = 0; }
                if (age > 13000 && again && !front) { notRefreshed(); return; }
                if (age > 13000 && !front) { bringUp("Couldn't tidy this page, so here's the original."); select(story.getUrl(), 100); }
                again(me);
              });
            });
        });
    }

    void again(int me) { if (SystemClock.uptimeMillis() - began < 180000 && reads < 999) story.postDelayed(() -> read(me), front ? 900 : 120); }

    void bringUp(String why) {
        if (!front) {
            front = whole = true;
            story.getSettings().setBlockNetworkImage(false);
            if (skipped && reads < 999) { skipped = false; story.evaluateJavascript("window.oldPage=1", null); story.reload(); }  // Now with everything
            storyBox.bringToFront();
            story.requestFocus();
        }
        ready(false, why);
        copy.setVisibility(factsOn() && !ai.state.equals("no") ? View.VISIBLE : View.GONE);  // Only useful with Just the facts
    }

    void showClean(JSONObject o) throws org.json.JSONException {
        android.util.Log.i("fork", "ready in " + (SystemClock.uptimeMillis() - began) + " ms");
        o.put("force", true);
        closeStory();
        home.evaluateJavascript("showArticle(" + o.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")", null);
    }

    String asset(String name) {
        try (java.io.InputStream in = getAssets().open(name)) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }

    void notRefreshed() { closeStory(); say("Couldn't refresh this story. Check your connection."); }

    void closeStory() {
        if (again) { again = false; home.evaluateJavascript("refreshed()", null); }
        opened++;
        later = null;
        front = false;
        home.bringToFront();
        waiting = false;
        storyBox.setVisibility(View.GONE);
        story.stopLoading();
        story.loadUrl("about:blank");
        home.requestFocus();
    }

    /** Runs when the story first shows and again when it has fully loaded, unless a copy is under way. */
    void select(String u, int delay) {
        if (!isNews(Uri.parse(u))) return;
        story.postDelayed(() -> {
            if (waiting || !front) return;
            key(KeyEvent.KEYCODE_A);
            shown = true;
            ready(true, "Ready to copy");
        }, delay);
    }

    void ready(boolean on, String text) { copy.setEnabled(on); copy.setAlpha(on ? 1f : 0.45f); copy.setText(t("Copy story")); hint.setText(t(text)); }

    void key(int code) {
        story.requestFocus();
        long t = SystemClock.uptimeMillis();
        for (int a : new int[]{KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP})
            story.dispatchKeyEvent(new KeyEvent(t, t, a, code, 0, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON));
    }

    void copyStory() {
        waiting = true;
        ready(false, "Copying…");
        key(KeyEvent.KEYCODE_A);  // Selects again in case a touch cleared it
        story.postDelayed(() -> key(KeyEvent.KEYCODE_C), 250);
        story.postDelayed(() -> { if (waiting) { waiting = false; ready(true, "Couldn't get this story. If it's on screen, tap Copy again."); } }, 4000);
    }

    void takeCopy() {
        if (!front || !hasWindowFocus()) return;
        ClipData c = clip.getPrimaryClip();
        CharSequence t = c == null || c.getItemCount() == 0 ? null : c.getItemAt(0).getText();
        if (t == null || t.toString().trim().length() < 200) return;
        closeStory();
        put(t.toString());
    }

    void put(String text) { pending = text; flush(); }

    void flush() {
        if (pending == null || !homeReady) return;
        String js = "(function(t){" + "tidy(t)" + "})(" + JSONObject.quote(pending).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")";
        pending = null;
        home.evaluateJavascript(js, null);
    }

    void handle(Intent i) {
        if (i == null) return;
        if ("update".equals(i.getAction())) { update(); return; }
        if ("roundup".equals(i.getAction())) { round = i.getStringExtra("stories"); fromLink = false; closeStory(); showRound(); return; }
        if (Intent.ACTION_SEND.equals(i.getAction())) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://(www\\.)?walesonline\\.co\\.uk(/[^\\s\"<>]*)?").matcher(t == null ? "" : t);
            if (m.find()) fromOutside(Uri.parse(m.group()));
            else android.widget.Toast.makeText(this, t("No WalesOnline link in that."), android.widget.Toast.LENGTH_LONG).show();
        } else if (Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null && i.getData().isHierarchical()) {
            if (fromFacebook(i)) facebook("asked");  // It already works
            String u = "walesfork".equals(i.getScheme()) ? i.getData().getQueryParameter("u") : i.getDataString();
            if (u != null) fromOutside(Uri.parse(u));
        }
    }

    String round;  // The stories of a round-up that was tapped, until the page can show them

    void showRound() {
        if (round == null || !homeReady) return;
        try { home.evaluateJavascript("showRound(" + new org.json.JSONArray(round).toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + ")", null); }
        catch (org.json.JSONException e) { android.util.Log.w("morning", "bad round-up", e); }
        round = null;
    }

    /** The round-up's switch and time. Android 13 and newer ask the reader before an app may show notifications. */
    void morning(String what) {
        if ("time".equals(what)) {
            int t = Morning.time(this);
            new android.app.TimePickerDialog(this, (v, h, m) -> { Morning.time(this, h * 60 + m); tellPage(); }, t / 60, t % 60, android.text.format.DateFormat.is24HourFormat(this)).show();
            return;
        }
        boolean on = "on".equals(what);
        if (on && !Morning.allowed(this)) {
            if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
            else notifySettings();
            return;
        }
        Morning.on(this, on);
        tellPage();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] given) {
        if (code != 1 || given.length == 0) { tellPage(); return; }
        if (given[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) morning("on");
        // After two refusals Android stops asking, so its own settings are the only way left.
        else if (!shouldShowRequestPermissionRationale(names[0])) notifySettings();
        else { say("The round-up needs notifications. Turn it on again to allow them."); tellPage(); }
    }

    boolean wantsMorning;  // Turned on, but waiting for the reader to allow notifications in Android's settings

    void notifySettings() {
        asking = true;
        new android.app.AlertDialog.Builder(this).setTitle(t("Allow notifications?")).setMessage(t("The morning round-up is a notification, and they are off for this app. Turn them on in the next screen, then come back."))
            .setPositiveButton(t("Continue"), (d, w) -> { wantsMorning = true; startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName())); })
            .setNegativeButton(t("Not now"), null).setOnDismissListener(d -> { asking = false; tellPage(); }).show();
    }

    /** The reader's own area: its tab, the round-up and the widget all follow it. */
    void area(String name) {
        getPreferences(0).edit().putBoolean("askedArea", true).apply();
        if (name != null) {
            Feeds.area(this, name);
            home.evaluateJavascript("areaSet()", null);
            Widget.refresh(this);
        }
        home.postDelayed(this::offers, 400);
    }

    /** A link tapped or shared in another app. Stories open here; the site's other pages go to Chrome. */
    void fromOutside(Uri u) {
        String host = u.getHost(), path = u.getPath() == null ? "" : u.getPath();
        if (host == null || !(host.equalsIgnoreCase(NEWS) || ("www." + host).equalsIgnoreCase(NEWS))) return;
        Uri clean = new Uri.Builder().scheme("https").authority(NEWS).path(path).build();  // Drops tracking codes
        if (path.matches(STORY)) { fromLink = true; openStory(clean); return; }
        if (path.length() < 2) { fromLink = false; closeStory(); if (homeReady) home.evaluateJavascript("history.replaceState(null,'',location.pathname);view('news')", null); return; }  // The front page is the news list
        try { startActivity(new Intent(Intent.ACTION_VIEW, clean).setPackage("com.android.chrome")); }
        catch (android.content.ActivityNotFoundException e) { fromLink = true; openStory(clean); }
    }

    String t(String s) { return Welsh.t(this, s); }

    void speak(String l) {
        Welsh.choose(this, l);
        if ("cy".equals(l)) welsh.prepare();
        tellPage();
    }

    int watch;

    /** Returns from an Android settings screen by itself once the reader has done what was asked there. */
    void comeBack(java.util.function.BooleanSupplier done) {
        int me = ++watch;
        long end = SystemClock.uptimeMillis() + 180000;
        home.postDelayed(new Runnable() {
            @Override public void run() {
                if (me != watch || isDestroyed() || SystemClock.uptimeMillis() > end) return;
                if (!done.getAsBoolean()) { home.postDelayed(this, 300); return; }
                if (!hasWindowFocus()) startActivity(new Intent(NewsActivity.this, NewsActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }
        }, 600);
    }

    /** Both of the site's addresses are switched on for this app. */
    boolean linksOn() {
        if (android.os.Build.VERSION.SDK_INT < 31) return false;
        try {
            android.content.pm.verify.domain.DomainVerificationUserState s = getSystemService(android.content.pm.verify.domain.DomainVerificationManager.class).getDomainVerificationUserState(getPackageName());
            if (s == null || !s.isLinkHandlingAllowed()) return false;
            for (int on : s.getHostToStateMap().values()) if (on == android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_NONE) return false;
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }

    /** Android only sends the site's links here after the reader says so once on its own settings screen. */
    boolean askForLinks() {
        if (android.os.Build.VERSION.SDK_INT < 31 || getPreferences(0).getBoolean("asked", false)) return false;
        try {
            android.content.pm.verify.domain.DomainVerificationUserState s = getSystemService(android.content.pm.verify.domain.DomainVerificationManager.class).getDomainVerificationUserState(getPackageName());
            Integer on = s == null ? null : s.getHostToStateMap().get(NEWS_LINKS);
            if (on != null && on != android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_NONE && s.isLinkHandlingAllowed()) return false;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
        setUpLinks();
        return true;
    }

    void setUpLinks() {
        asking = true;
        new android.app.AlertDialog.Builder(this).setTitle(t("Open WalesOnline links here?"))
            .setMessage(t("samsung".equalsIgnoreCase(android.os.Build.MANUFACTURER) ? "On the next screen, tap Supported web addresses and turn on both walesonline.co.uk switches. The app then comes back by itself." : "On the next screen, tap Add link, tick both walesonline.co.uk boxes, then tap Add. The app then comes back by itself."))
            .setPositiveButton(t("Set up"), (d, w) -> { asked(); linkSettings(); comeBack(this::linksOn); })
            .setNegativeButton(t("Not now"), (d, w) -> asked()).setOnDismissListener(d -> asking = false).show();
    }

    /** Android's own screen for which links open in this app. */
    void linkSettings() { startActivity(new Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:" + getPackageName()))); }

    static final String FACEBOOK = "com.facebook.katana";

    boolean hasFacebook() {
        try { return getPackageManager().getApplicationInfo(FACEBOOK, 0).enabled; }
        catch (android.content.pm.PackageManager.NameNotFoundException e) { return false; }
    }

    /** Facebook opens links inside itself until the reader ticks a box in its settings. No app can tick it for them, so the page shows how. */
    void facebook(String what) {
        if ("asked".equals(what)) getPreferences(0).edit().putBoolean("askedFacebook", true).apply();
        else if ("how".equals(what)) {
            // Without the web addresses, the links would only move to the browser.
            if (android.os.Build.VERSION.SDK_INT >= 31 && !linksOn()) { stepsNext = true; setUpLinks(); }
            else home.evaluateJavascript("facebookSteps()", null);
        } else if ("open".equals(what)) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("fb://settings")).setPackage(FACEBOOK).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (android.content.ActivityNotFoundException | SecurityException e) {
                Intent app = getPackageManager().getLaunchIntentForPackage(FACEBOOK);
                if (app != null) startActivity(app); else say("Couldn't open Facebook.");
            }
        }
    }

    boolean fromFacebook(Intent i) {
        Uri from = getReferrer();
        return i.getData().getQueryParameter("fbclid") != null || from != null && FACEBOOK.equals(from.getHost());
    }

    void asked() { getPreferences(0).edit().putBoolean("asked", true).apply(); }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); handle(i); }

    /** Back closes the story, then the facts or the Paste sheet, and only then leaves the app. */
    @Override public void onBackPressed() {
        if (front) { closeStory(); home.evaluateJavascript("goBack()", null); leave(); }
        else if (homeReady && fromLink) home.evaluateJavascript("mode", m -> { home.evaluateJavascript("goBack()", null); if (!"\"facts\"".equals(m) && !"\"settings\"".equals(m)) leave(); });
        else if (homeReady) home.evaluateJavascript("goBack()", r -> { if (!"true".equals(r)) super.onBackPressed(); });
        else super.onBackPressed();
    }

    /** Back from a story that another app opened returns to that app. */
    void leave() { if (fromLink) { fromLink = false; moveTaskToBack(true); } }

    /** A phone whose AI was still setting itself up may have it now. */
    @Override protected void onResume() {
        super.onResume();
        if (ai.state.equals("no")) ai.check();
        if (wantsUpdate) { wantsUpdate = false; if (getPackageManager().canRequestPackageInstalls()) Updater.install(this); }
        if (wantsMorning) { wantsMorning = false; if (Morning.allowed(this)) morning("on"); }
        tellPage();  // Notifications may have been switched off meanwhile
        Updater.look(this, false);
    }

    /** The widget then shows what was just read here. */
    @Override protected void onStop() {
        super.onStop();
        android.content.Context c = getApplicationContext();
        new Thread(() -> Widget.draw(c)).start();
    }

    /** Android asks once whether this app may install its own updates. */
    void update() {
        if (Updater.next(this).isEmpty()) return;
        if (getPackageManager().canRequestPackageInstalls()) { Updater.install(this); return; }
        asking = true;
        new android.app.AlertDialog.Builder(this).setTitle(t("Let WalesOffline update itself?"))
            .setMessage(t("On the next screen, turn on Allow from this source. The app then comes back and updates. You only do this once."))
            .setPositiveButton(t("Continue"), (d, w) -> { wantsUpdate = true; startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))); comeBack(() -> getPackageManager().canRequestPackageInstalls()); })
            .setNegativeButton(t("Not now"), null).setOnDismissListener(d -> asking = false).show();
    }

    /** Buttons on our own page that need the phone: walesai://theme/dark, walesai://facts/on, off or ask. */
    void fromPage(Uri u) {
        String what = u.getHost(), k = String.valueOf(u.getLastPathSegment());
        if ("update".equals(what)) { if ("now".equals(k)) update(); else Updater.look(this, true); }
        else if ("facebook".equals(what)) facebook(k);
        else if ("links".equals(what)) { if (android.os.Build.VERSION.SDK_INT >= 31) { if (linksOn()) linkSettings(); else setUpLinks(); } }
        else if ("news".equals(what)) offers();  // "What's new" was closed
        else if ("area".equals(what)) area(u.getQueryParameter("name"));
        else if ("morning".equals(what)) morning(k);
        else if ("story".equals(what)) { if (current != null) openStory(current, true); }
        else if ("lang".equals(what)) {
            // The first time, the page also says whether to use the Welsh name and logo.
            if (u.getQueryParameter("name") != null) brand("1".equals(u.getQueryParameter("name")), "1".equals(u.getQueryParameter("logo")), false);
            if ("cy".equals(k)) getPreferences(0).edit().putBoolean("askedWelsh", true).apply();
            speak("cy".equals(k) ? "cy" : "en");
        }
        else if ("brand".equals(what)) { brand("1".equals(u.getQueryParameter("name")), "1".equals(u.getQueryParameter("logo")), true); }
        else if ("theme".equals(what)) getPreferences(0).edit().putString("theme", k).apply();
        else if ("facts".equals(what) && "ask".equals(k)) home.evaluateJavascript("lastText", r -> {
            try { ai.ask(new org.json.JSONArray("[" + r + "]").getString(0), a -> home.evaluateJavascript("phoneFacts(" + js(a) + ")", null)); }
            catch (org.json.JSONException e) { say("Couldn't read this story. Open it again."); }
        });
        else if ("facts".equals(what)) factsOn("on".equals(k));
    }

    /**
     * A new name or logo switches the launcher entry, and Android closes whatever was opened from the old one.
     * So the app first opens itself again directly, and the new screen does the switch.
     */
    void brand(boolean name, boolean logo, boolean fromSettings) {
        if (!Brand.set(this, name, logo)) return;
        rebrand = true;
        toSettings = fromSettings;
        finishAndRemoveTask();  // Android goes by the entry the whole task was opened from, so it has to be a new one
        startActivity(new Intent(this, NewsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    boolean factsOn() { return getPreferences(0).getBoolean("facts", false); }

    void factsOn(boolean on) {
        getPreferences(0).edit().putBoolean("facts", on).putBoolean("askedAI", true).apply();
        if (on) ai.prepare();
        tellPage();
    }

    void tellPage() {
        if (!homeReady || isDestroyed()) return;
        int at = Morning.time(this);
        java.util.Calendar day = java.util.Calendar.getInstance();
        day.set(java.util.Calendar.HOUR_OF_DAY, at / 60);
        day.set(java.util.Calendar.MINUTE, at % 60);
        String clock = android.text.format.DateFormat.getTimeFormat(this).format(day.getTime());
        try { home.evaluateJavascript("morning(" + js(new JSONObject().put("on", Morning.on(this) && Morning.allowed(this)).put("time", clock)) + ");phoneAI(" + js(new JSONObject().put("state", ai.state).put("pct", ai.percent).put("on", factsOn())) + ");appUpdate(" + js(Updater.forPage(this)) + ");brand(" + js(new JSONObject().put("name", Brand.welshName(this)).put("logo", Brand.welshLogo(this)).put("facebook", hasFacebook()).put("links", android.os.Build.VERSION.SDK_INT < 31 ? "" : linksOn() ? "on" : "off").put("asked", "cy".equals(Welsh.lang(this)) || getPreferences(0).getBoolean("askedWelsh", false))) + ");language('" + ("cy".equals(Welsh.lang(this)) ? "cy" : "en") + "','" + welsh.state + "')", null); }
        catch (org.json.JSONException e) { throw new IllegalStateException(e); }
    }

    static String js(JSONObject o) { return o.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029"); }

    /** The phone's AI changed: tell the page, and offer it once if this phone has it. */
    void aiChanged() {
        if (isDestroyed()) return;
        tellPage();
        if (ai.justReady && factsOn()) { ai.justReady = false; say("Just the facts is ready."); }
        offers();
    }

    /** First-time questions, one at a time, never over a story: links, then the area, then the phone's AI, then Facebook. */
    void offers() {
        if (!homeReady || asking || !hasWindowFocus() || fromLink || storyBox.getVisibility() == View.VISIBLE) return;
        if (stepsNext && linksOn()) { stepsNext = false; home.evaluateJavascript("facebookSteps()", null); return; }
        if (askForLinks()) return;
        if (!getPreferences(0).getBoolean("askedArea", false)) { home.evaluateJavascript("areaAsk(true)", null); return; }
        if (ai.state.equals("checking")) return;
        if (getPreferences(0).getBoolean("askedAI", false) || ai.state.equals("no")) {
            if (!getPreferences(0).getBoolean("askedFacebook", false) && hasFacebook() && (android.os.Build.VERSION.SDK_INT < 31 || linksOn())) home.evaluateJavascript("facebookAsk()", null);
            return;
        }
        asking = true;
        new android.app.AlertDialog.Builder(this).setTitle(t("Turn on Just the facts?"))
            .setMessage(t("Your phone has its own AI that can shorten a story to a few bullet points. It's free, needs no login, and the story stays on your phone.") + (ai.state.equals("can") ? "\n\n" + t("It needs a one-off download, so Wi-Fi is best.") : ""))
            .setPositiveButton(t("Set up"), (d, w) -> factsOn(true))
            .setNegativeButton(t("Not now"), (d, w) -> factsOn(false))
            .setOnDismissListener(d -> asking = false).show();
    }

    @Override public void onWindowFocusChanged(boolean on) { super.onWindowFocusChanged(on); if (on) offers(); }

    @Override protected void onDestroy() {
        if (Updater.changed == tell) Updater.changed = null;
        clip.removePrimaryClipChangedListener(copied);
        homeReady = false;
        // The pages would otherwise carry on out of sight after the app has reopened itself.
        for (WebView v : new WebView[]{home, story}) { ((android.view.ViewGroup) v.getParent()).removeView(v); v.destroy(); }
        ai.close();
        welsh.close();
        super.onDestroy();
    }

    void say(String s) { android.widget.Toast.makeText(this, t(s), android.widget.Toast.LENGTH_LONG).show(); }

    int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundColor(night() ? 0xff121212 : 0xffffffff);
        l.setClickable(true);
        return l;
    }

    boolean night() {
        String t = getPreferences(0).getString("theme", "phone");
        if (!"phone".equals(t)) return "dark".equals(t);
        return (getResources().getConfiguration().uiMode & 0x30) == 0x20;
    }

    TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(15);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(night() ? 0xffb3b3b3 : 0xff595959);
        t.setPadding(dp(16), dp(10), dp(16), dp(4));
        return t;
    }

    /** The same red bar and wordmark as the page, so moving between them feels like one app. */
    LinearLayout header(View.OnClickListener back) {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(RED);
        bar.setMinimumHeight(dp(56));
        bar.setPadding(back == null ? dp(16) : dp(4), 0, dp(16), 0);
        if (back != null) {
            ImageButton x = new ImageButton(this);
            x.setImageResource(R.drawable.back);
            x.setContentDescription(t("Back to the news"));
            x.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55ffffff), null, null));
            x.setOnClickListener(back);
            bar.addView(x, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        TextView t = wordmark = new TextView(this);
        t.setText(wordmark());
        t.setTextColor(Color.WHITE);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 27);
        t.setLetterSpacing(-0.015f);
        bar.addView(t);
        return bar;
    }

    /** "Wales" and "Cymru" are both five letters, in bold. */
    SpannableString wordmark() {
        SpannableString name = new SpannableString(Brand.name(this));
        name.setSpan(new TypefaceSpan(getResources().getFont(R.font.signika_700)), 0, 5, 0);
        name.setSpan(new TypefaceSpan(getResources().getFont(R.font.signika_300)), 5, name.length(), 0);
        return name;
    }

    LinearLayout.LayoutParams barParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(56));
        p.setMargins(dp(16), dp(4), dp(16), dp(14));
        return p;
    }

    Button button(String s, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(s);
        x.setAllCaps(false);
        x.setTextSize(18);
        x.setTextColor(Color.WHITE);
        x.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable red = new GradientDrawable();
        red.setColor(RED);
        red.setCornerRadius(dp(8));
        x.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55000000), red, null));
        x.setStateListAnimator(null);
        x.setOnClickListener(l);
        return x;
    }
}
