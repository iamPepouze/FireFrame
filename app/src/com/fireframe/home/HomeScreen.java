package com.fireframe.home;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// The whole home screen as one view. MainActivity shows it as an app; HomeService shows the same view
// as an overlay the instant Amazon's home screen opens, because Fire OS holds app launches back for
// 5 seconds after the Home button.
public class HomeScreen extends FrameLayout {
    // What this home screen is shown by: the App screen (MainActivity) or a service drawing the Overlay. Whatever
    // only one of them can do goes through here; a host that can't do something does nothing for it.
    interface Host {
        boolean isAppScreen(); // else the Overlay
        // The Quick menu is done: QuickMenu.HUD_CLOSED if it was just closed, else the choice. Only the accessibility
        // service has one.
        void quickMenuClosed(int which);
        void menusClosed(); // the last menu open on this screen has closed
        // Opens an app by pressing its tile on Amazon's launcher, else otherwise. False if this host can't.
        boolean launchThroughAmazon(String label, Runnable otherwise);
        void finish();
        // The night veil over other apps, until #6 moves it to the accessibility service.
        void setNightVeil(float alpha);
    }

    // White logos in assets/logos. Apps without one show their own icon in grey.
    static final Map<String, String> LOGOS = new HashMap<>();
    static {
        String[][] m = {
            {"com.netflix.ninja", "netflix"},
            {"com.amazon.firebat", "primevideo"}, {"com.amazon.amazonvideo.livingroom", "primevideo"},
            {"com.amazon.firetv.youtube", "youtube"}, {"com.google.android.youtube.tv", "youtube"},
            {"com.amazon.firetv.youtube.tv", "youtube"}, {"com.google.android.youtube.tvunplugged", "youtube"},
            {"com.crunchyroll.crunchyroid", "crunchyroll"},
            {"com.wbd.stream", "max"}, {"com.hbo.hbonow", "hbo"},
            {"com.apple.atve.amazon.appletv", "appletv"}, {"com.apple.atve.androidtv.appletv", "appletv"},
            {"com.cbs.ott", "paramountplus"}, {"com.plexapp.android", "plex"},
            {"com.spotify.tv.android", "spotify"},
            {"tv.twitch.android.viewer", "twitch"}, {"tv.twitch.android.app", "twitch"},
            {"com.tubitv", "tubi"}, {"com.tubitv.ott", "tubi"},
            {"org.jellyfin.androidtv", "jellyfin"}, {"org.xbmc.kodi", "kodi"},
            {"com.zdf.android.mediathek", "zdf"},
            {"de.swr.ard.avp.mobile.android.amazon", "ard"},
        };
        for (String[] e : m) LOGOS.put(e[0], e[1]);
    }

    // Other home screens, and Fire OS internals that list themselves as apps, never show up.
    static final Set<String> HIDDEN = new HashSet<>(Arrays.asList(
        Takeover.AMAZON_HOME, "com.google.android.tvlauncher", "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher",
        "com.amazon.ftv.profilepicker", "com.amazon.ftv.screensaver", "com.amazon.ssm",
        "com.amazon.vizzini.ftvcds", "com.android.providers.downloads.ui"));

    static final int DOCK = 0, DRAWER = 1, FOLDER = 2, PICK = 3; // where an app's tile is shown; PICK: choosing apps for a folder
    static final String HIDDEN_TOKEN = "hidden"; // the grid of hidden apps; OK on one shows it again

    final DecelerateInterpolator ease = new DecelerateInterpolator(2f);
    final Map<String, Bitmap> logoCache = new HashMap<>();
    final List<ViewGroup> layers = new ArrayList<>();

    SharedPreferences prefs;
    Store store; // the same storage as prefs, as a Store
    Options options; // the user's Settings, on the same storage as prefs
    final Fetcher fetcher; // the weather, the pictures of the day and the Update check, shared with the other copy
    PackageManager pm;
    int screenW, screenH;
    float s;
    Typeface medium, semibold;
    FrameLayout root, base;
    ImageView wallView, wallFade; // wallFade fades the next photo in over wallView
    GlassView glass;
    LinearLayout dockRow;
    HorizontalScrollView dockScroller;
    TextView arrowLeft, arrowRight; // with separate tiles: more apps off to that side
    TextView caption, clock, dateLine;
    final SettingsPages settings = new SettingsPages(this);
    final Look look = new Look(this);
    final Wallpapers wall = new Wallpapers(this);
    final MoveMode move = new MoveMode(this);
    final QuickMenu hud = new QuickMenu(this);
    final Folders folders = new Folders(this);
    final Welcome welcome = new Welcome(this);
    final List<ObjectAnimator> wiggles = new ArrayList<>(); // tiles wiggling while their menu is open
    final List<View> wiggling = new ArrayList<>();
    TextView moveHint;

    // TextClock stops ticking in an overlay window, so the time is kept here: updated on the minute.
    // The same minute tick also keeps the date and weather, moves the slideshow on, and fetches whatever is due.
    final Runnable tick = new Runnable() {
        @Override public void run() {
            String clockPref = options.get(Options.CLOCK);
            boolean h24 = "24".equals(clockPref) || ("auto".equals(clockPref) && android.text.format.DateFormat.is24HourFormat(ctx));
            clock.setText(android.text.format.DateFormat.format(h24 ? "H:mm" : "h:mm", new java.util.Date()));
            wall.maybeSlide();
            look.applyNight();
            fetcher.fetchDue();
            look.updateDateLine();
            removeCallbacks(this);
            postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
        }
    };
    final Dock dock; // the Dock itself, shared with the other copy
    // The Shown dock as its tiles are drawn, in order. In Move mode it is the draft order, until the move ends.
    List<String> drawn = new ArrayList<>();
    boolean appsChanged;
    static int lastDock; // the dock app last focused, in either copy
    int builtRevision = -1, builtDisplay = -1; // the Dock's revisions the tiles were last built with
    boolean dockBuilt;
    ValueAnimator dockAnim;

    // A source the Fetcher fetched has new data: show it.
    final Fetcher.Listener fetched = source -> {
        if (source == Fetcher.Source.WEATHER) look.updateDateLine();
        else if (source == Fetcher.Source.UPDATE) {
            String v = Updater.available(getContext());
            if (v != null && isShown()) showCaption(String.format(L.t("FireFrame %s is out. Update it from Settings, top right."), v));
        } else wall.pictureFetched();
    };

    final BroadcastReceiver timeChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { tick.run(); }
    };

    final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            appsChanged = true;
            if (hasWindowFocus() && layers.isEmpty()) buildDock();
        }
    };

    final Context ctx;
    final Host host;

    HomeScreen(Context c, Host host) {
        super(c);
        ctx = c;
        this.host = host;
        prefs = ctx.getSharedPreferences("fireframe", Context.MODE_PRIVATE);
        store = PrefsStore.of(ctx);
        options = new Options(store);
        fetcher = FireFrameApp.fetcher(ctx);
        L.lang = options.get(Options.LANG);
        pm = ctx.getPackageManager();
        dock = FireFrameApp.dock(ctx);
        DisplayMetrics dm = new DisplayMetrics();
        ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
        screenW = Math.max(dm.widthPixels, dm.heightPixels);
        screenH = Math.min(dm.widthPixels, dm.heightPixels);
        s = screenW / 1920f; // laid out at 1920x1080, scaled to the real screen
        medium = Typeface.createFromAsset(ctx.getAssets(), "fonts/Inter-Medium.ttf");
        semibold = Typeface.createFromAsset(ctx.getAssets(), "fonts/Inter-SemiBold.ttf");

        root = this;
        root.setBackgroundColor(0xFF000000);
        wallView = new ImageView(ctx);
        wallView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(wallView, new FrameLayout.LayoutParams(-1, -1));
        wallFade = new ImageView(ctx);
        wallFade.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallFade.setAlpha(0f);
        root.addView(wallFade, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(ctx);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x66000000, 0}));
        root.addView(scrim, new FrameLayout.LayoutParams(-1, px(300)));

        base = new FrameLayout(ctx);
        root.addView(base, new FrameLayout.LayoutParams(-1, -1));
        // Night mode: a dark, warm veil over everything, kept on top of the menus too.
        nightScrim = new View(ctx);
        nightScrim.setBackgroundColor(0xFF140A02);
        nightScrim.setAlpha(0f);
        root.addView(nightScrim, new FrameLayout.LayoutParams(-1, -1));

        clock = new TextView(ctx);
        style(clock, 66, medium);
        clock.setShadowLayer(px(16), 0, px(2), 0x40000000);
        base.addView(clock, at(140, 60, -2, -2));

        // Under the clock: the date and the weather, if they're turned on in the settings.
        dateLine = new TextView(ctx);
        style(dateLine, 28, medium);
        dateLine.setAlpha(0.85f);
        dateLine.setShadowLayer(px(10), 0, px(1), 0x80000000);
        dateLine.setVisibility(View.GONE);
        base.addView(dateLine, at(142, 140, -2, -2));

        // Top right: night mode (when turned on in the settings), wallpaper, all apps, settings.
        moonBtn = addIconView(new HudIcon(this, QuickMenu.HUD_SLEEP), 1920 - 140 - 76 * 4 - 24 * 3, new View.OnClickListener() {
            @Override public void onClick(View v) { look.toggleNight(); }
        });
        imageBtn = addIcon("image", 1920 - 140 - 76 * 3 - 24 * 2, new View.OnClickListener() {
            @Override public void onClick(View v) { wall.nextWallpaper(); }
        });
        gridBtn = addIcon("grid_view", 1920 - 140 - 76 * 2 - 24, new View.OnClickListener() {
            @Override public void onClick(View v) { openDrawer(v); }
        });
        settingsBtn = addIcon("settings", 1920 - 140 - 76, new View.OnClickListener() {
            @Override public void onClick(View v) { openSettingsMenu(v); }
        });
        fixTopFocus();

        caption = new TextView(ctx);
        style(caption, 22, medium);
        caption.setAlpha(0);
        caption.setShadowLayer(px(10), 0, px(1), 0x80000000);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.RIGHT);
        clp.topMargin = px(158);
        clp.rightMargin = px(140);
        base.addView(caption, clp);

        // While a dock tile is being moved: what the remote does.
        moveHint = new TextView(ctx);
        style(moveHint, 26, medium);
        moveHint.setGravity(Gravity.CENTER);
        moveHint.setShadowLayer(px(10), 0, px(1), 0x80000000);
        moveHint.setVisibility(View.GONE);
        base.addView(moveHint, at(0, 934, 1920, -2));

        // The dock: a frosted glass bar, its apps scrolling sideways inside it.
        glass = new GlassView(this, 46, look.glassTint());
        dockScroller = new HorizontalScrollView(ctx) {
            @Override
            protected int computeScrollDeltaToGetChildRectOnScreen(Rect r) {
                return dockTiles() ? tileScrollDelta(r) : super.computeScrollDeltaToGetChildRectOnScreen(r);
            }

            @Override
            protected void onScrollChanged(int l, int t, int oldl, int oldt) {
                super.onScrollChanged(l, t, oldl, oldt);
                updateArrows();
            }
        };
        dockScroller.setHorizontalScrollBarEnabled(false);
        dockScroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        dockRow = new LinearLayout(ctx);
        dockRow.setClipChildren(false); // focused tiles grow a little past the row
        dockRow.addOnLayoutChangeListener((rv, l1, t1, r1, b1, l0, t0, r0, b0) -> updateArrows());
        dockScroller.setClipChildren(false);
        dockScroller.addView(dockRow, new FrameLayout.LayoutParams(-2, -1));
        glass.addView(dockScroller, new FrameLayout.LayoutParams(-1, -1));
        base.addView(glass, at(100, 910 - (tileH() + 30), 1720, tileH() + 30));
        arrowLeft = dockArrow("‹");
        arrowRight = dockArrow("›");

        wall.showWallpaper(wall.wallpaperKey());
        buildDock();
        look.applyNight();
        look.applyClockSize();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        ctx.registerReceiver(packagesChanged, f);
        IntentFilter time = new IntentFilter(Intent.ACTION_TIME_CHANGED); // the TV syncs its clock after boot
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ctx.registerReceiver(timeChanged, time);
        fetcher.listen(fetched);
        tick.run();
    }

    @Override
    protected void onDetachedFromWindow() {
        ctx.unregisterReceiver(packagesChanged);
        ctx.unregisterReceiver(timeChanged);
        fetcher.unlisten(fetched);
        removeCallbacks(tick);
        move.cancelMoveQuiet();
        super.onDetachedFromWindow();
    }

    // fireframe.sh wallpaper starts the app with --es wallpaper custom (or a bundled name), and
    // --es from <photo in /data/local/tmp>: since Android 11 adb can't write into the app's folder.
    // More extras, for fireframe.sh: --es fromdir <folder of photos in /data/local/tmp> for the slideshow,
    // --es slide <minutes> (the same as --es set slide=<minutes>), --es weather_city <city or off>, and --es welcome run for the setup guide, and --es set key=value,key=value for any setting with a list of values.
    void applyExtras(Intent intent) {
        String w = intent == null ? null : intent.getStringExtra("wallpaper");
        String from = intent == null ? null : intent.getStringExtra("from");
        String fromDir = intent == null ? null : intent.getStringExtra("fromdir");
        String slide = intent == null ? null : intent.getStringExtra("slide");
        String city = intent == null ? null : intent.getStringExtra("weather_city");
        if (intent != null && "run".equals(intent.getStringExtra("welcome"))) post(welcome::start); // from fireframe.sh setup
        if (intent != null && "apps".equals(intent.getStringExtra("open"))) { // from the quick menu
            post(() -> { if (layers.isEmpty() && move.moving == null) openDrawer(dockRow.getChildCount() > 0 ? dockRow.getChildAt(0) : base); });
        }
        String set = intent == null ? null : intent.getStringExtra("set"); // "night=manual,dock_size=compact"
        if (set != null) changed(options.apply(set));
        if (slide != null) changed(options.applySlide(slide)); // the same as set slide=N
        if (city != null) settings.setCity(city.trim(), null);
        if (fromDir != null && wall.copyPhotos(new File(fromDir)) && w == null) {
            List<String> c = wall.choices();
            for (String k : c) if (k.startsWith(Wallpapers.PHOTO)) { w = k; break; }
        }
        if (from != null && wall.customWallpaper() != null) {
            try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(wall.customWallpaper())) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            } catch (Exception e) {
                return;
            }
        }
        if (w == null || !wall.choices().contains(w)) return;
        if (Wallpapers.CUSTOM.equals(w)) { Wallpapers.cachedKey = null; Wallpapers.photoVersion++; } // a new photo under the same name
        prefs.edit().putString("wallpaper", w).apply();
    }

    // Does what a change of Settings affects, each kind once, in this order. Options says which kinds a
    // Setting affects; this is the one place that knows what each kind does.
    void changed(Set<Options.Effect> e) {
        if (e.isEmpty()) return;
        if (e.contains(Options.Effect.LANGUAGE)) L.lang = options.get(Options.LANG);
        if (e.contains(Options.Effect.SLIDESHOW)) prefs.edit().putLong("slide_at", System.currentTimeMillis()).apply();
        if (e.contains(Options.Effect.WEATHER)) fetcher.fetchNow(Fetcher.Source.WEATHER);
        if (e.contains(Options.Effect.GLASS)) look.applyGlass();
        // How the Dock is drawn: folder names and labels in the new language, the tiles' size and the dock's width.
        // The other copy rebuilds its Dock too, the next time it is shown.
        if (e.contains(Options.Effect.DOCK)) {
            dock.displayChanged();
            buildDock();
        }
        if (e.contains(Options.Effect.CLOCK)) look.applyClockSize();
        if (e.contains(Options.Effect.NIGHT)) {
            prefs.edit().remove("night_ov").apply(); // a change of the setting overrides the moon button
            look.applyNight();
            // The overlay's copy drives the veil over other apps; without this it would only hear of the change on its next minute.
            if (HomeService.running != null && HomeService.running.overlay != null) HomeService.running.overlay.look.applyNight();
        }
        if (e.contains(Options.Effect.WALLPAPER)) wall.newSource();
        if (e.contains(Options.Effect.SCREEN)) tick.run();
    }

    // Called whenever this screen comes to the front: catch up on changes made by the other copy
    // (the app or the overlay) or by installs and uninstalls. reset: Home was pressed, so close any
    // menus and go back to the dock.
    static long homeResetAt; // when the overlay last took a Home press
    boolean snap; // while set, a focus change shows at once instead of fading
    View nightScrim, moonBtn, imageBtn, gridBtn, settingsBtn;

    // The overlay must not pass its focus on to the first button when it hides or shows: that button would be lit
    // for a moment and the focus would seem to jump from there to the dock. So focus is blocked until onShown
    // has put it on the dock.
    @Override
    public void setVisibility(int visibility) {
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        super.setVisibility(visibility);
    }

    void onShown(boolean reset) {
        // Home opens the overlay first and the app a moment later. Both must end up the same, or the focus
        // would jump from the dock back to where it was: so the app does the overlay's reset too.
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        long now = System.currentTimeMillis();
        if (reset) homeResetAt = now;
        else if (host.isAppScreen() && now - homeResetAt < 15000) {
            reset = true;
            homeResetAt = 0;
        }
        if (move.moving != null) move.endMove(false); // Home pressed mid-move: put the tile back
        // Settings changed in the other copy (the app or the overlay) show up here too.
        L.lang = options.get(Options.LANG);
        look.applyGlass();
        look.applyNight();
        look.applyClockSize();
        tick.run(); // fetches what is due, the Update check too
        if (reset) while (!layers.isEmpty()) closeLayer();
        if (!wall.wallpaperKey().equals(wall.shownWallpaper) || wall.seenPhotoVersion != Wallpapers.photoVersion) wall.showWallpaper(wall.wallpaperKey());
        if ((appsChanged || builtRevision != dock.revision() || builtDisplay != dock.displayRevision()) && layers.isEmpty()) buildDock();
        if (!layers.isEmpty() || dockRow.getChildCount() == 0) return;
        View f = findFocus();
        // Both copies keep focus on the same dock app, so swapping one for the other can't be seen.
        if (reset || f == null || f.getParent() == dockRow) {
            snap = true;
            dockRow.getChildAt(Math.min(lastDock, dockRow.getChildCount() - 1)).requestFocus();
            snap = false;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (move.moving != null) return move.moveKey(e);
        // A held OK that arrives as a long-press event (adb, some remotes) picks up the dock tile too.
        if ((e.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER || e.getKeyCode() == KeyEvent.KEYCODE_ENTER)
                && e.getAction() == KeyEvent.ACTION_DOWN && (e.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0 && layers.isEmpty()) {
            View f = findFocus();
            if (f != null && f.getParent() == dockRow) {
                move.startMove(f);
                return true;
            }
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !layers.isEmpty()) closeLayer();
            return true; // home screen: nothing behind it
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && e.getAction() == KeyEvent.ACTION_DOWN && layers.isEmpty()
                && "on".equals(options.get(Options.DOWN_APPS))) {
            View f = findFocus();
            if (f != null && f.getParent() == dockRow) {
                openDrawer(f);
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    // The keys a move does not take come here, to the usual handling.
    boolean superDispatchKeyEvent(KeyEvent e) { return super.dispatchKeyEvent(e); }

    // ---- Apps ----

    // Every app that can be opened, by name, except the ones the user hid.
    Map<String, String> installed() {
        return withoutHidden(installedAll());
    }

    Map<String, String> withoutHidden(Map<String, String> all) {
        Map<String, String> shown = new LinkedHashMap<>();
        for (Map.Entry<String, String> a : all.entrySet()) if (!dock.isHidden(a.getKey())) shown.put(a.getKey(), a.getValue());
        return shown;
    }

    // Every app that can be opened, hidden ones too.
    Map<String, String> installedAll() {
        final Map<String, String> labels = new HashMap<>();
        for (String cat : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                String p = r.activityInfo.packageName;
                if (!p.equals(ctx.getPackageName()) && !HIDDEN.contains(p) && !labels.containsKey(p))
                    labels.put(p, r.activityInfo.applicationInfo.loadLabel(pm).toString());
            }
        }
        List<String> names = new ArrayList<>(labels.keySet());
        Collections.sort(names, (a, b) -> labels.get(a).compareToIgnoreCase(labels.get(b)));
        Map<String, String> sorted = new LinkedHashMap<>();
        for (String p : names) sorted.put(p, labels.get(p));
        return sorted;
    }

    boolean isSystem(String p) {
        try {
            return (pm.getApplicationInfo(p, 0).flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        } catch (PackageManager.NameNotFoundException e) {
            return true;
        }
    }

    // Dock size, in the 1920x1080 layout. Compact fits a seventh app on the dock.
    boolean compact() { return "compact".equals(options.get(Options.DOCK_SIZE)); }
    int tileW() { return compact() ? 240 : 288; }
    int tileH() { return compact() ? 168 : 200; }

    // Dock style "Separate tiles": no glass bar, the tiles sit lower with a gap between them, and only whole tiles
    // are in view: the dock scrolls one tile at a time and arrows show that more apps are off to the side.
    boolean dockTiles() { return "tiles".equals(options.get(Options.DOCK_STYLE)); }
    boolean colorIcons() { return "color".equals(options.get(Options.ICONS)); }
    int dockGapPx() { return dockTiles() ? px(8) : 0; } // on each side of a tile
    int dockStepPx() { return px(tileW()) + 2 * dockGapPx(); }
    int dockVisible() { return Math.max(1, (px(1920) - 2 * px(70)) / dockStepPx()); } // 70 leaves the screen edges to the arrows

    LinearLayout.LayoutParams dockTileParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(tileW()), px(tileH()));
        lp.setMargins(dockGapPx(), 0, dockGapPx(), 0);
        return lp;
    }

    // Separate tiles: scroll just far enough to bring the selected tile into view, always by whole tiles.
    int tileScrollDelta(Rect r) {
        int step = dockStepPx(), x = dockScroller.getScrollX(), n = dockVisible();
        int maxFirst = Math.max(0, dockRow.getChildCount() - n);
        int i = (r.centerX() - dockScroller.getPaddingLeft()) / step;
        int first = Math.min(maxFirst, Math.round((float) x / step));
        if (i < first) first = i;
        else if (i >= first + n) first = i - n + 1;
        return Math.max(0, Math.min(maxFirst, first)) * step - x;
    }

    TextView dockArrow(String symbol) {
        TextView a = new TextView(ctx);
        style(a, 48, medium);
        a.setText(symbol);
        a.setGravity(Gravity.CENTER);
        a.setShadowLayer(px(8), 0, 0, 0xCC000000);
        a.setVisibility(View.GONE);
        base.addView(a, at(0, 0, 50, 50));
        return a;
    }

    void updateArrows() {
        if (arrowLeft == null) return;
        boolean on = dockTiles();
        int x = dockScroller.getScrollX();
        int max = dockRow.getWidth() - (dockScroller.getWidth() - dockScroller.getPaddingLeft() - dockScroller.getPaddingRight());
        arrowLeft.setVisibility(on && x > 0 ? View.VISIBLE : View.GONE);
        arrowRight.setVisibility(on && x < max ? View.VISIBLE : View.GONE);
    }

    void buildDock() {
        move.cancelMoveQuiet(); // the tiles are about to be replaced
        appsChanged = false;
        Map<String, String> all = installedAll(), apps = withoutHidden(all);
        dock.prune(all.keySet()); // uninstalled apps leave the dock and their Folders
        dock.defaultIfUnsaved(new ArrayList<>(all.keySet()), this::isSystem);
        builtRevision = dock.revision();
        builtDisplay = dock.displayRevision();
        View focused = findFocus();
        int keep = focused != null && focused.getParent() == dockRow ? dockRow.indexOfChild(focused) : 0;
        drawn = dock.shown();
        layoutDock(dockBuilt);
        dockBuilt = true;
        dockRow.removeAllViews();
        for (String p : drawn) {
            View t = Dock.isFolder(p) ? folders.folderTile(p, tileW(), tileH()) : tile(p, apps.get(p), tileW(), tileH(), DOCK, null);
            dockRow.addView(t, dockTileParams());
        }
        if (drawn.isEmpty()) {
            View add = plusTile();
            add.setOnClickListener(folders::openDockPicker);
            dockRow.addView(add, dockTileParams());
        }
        fixDockEdges();
        if (layers.isEmpty()) dockRow.getChildAt(Math.min(keep, dockRow.getChildCount() - 1)).requestFocus();
    }

    boolean dockFit() { return "on".equals(options.get(Options.DOCK_FIT)); }

    // Where a dock for this many tiles sits, in the 1920x1080 layout: the full width, or with "Dynamic dock" on,
    // centred and only as wide as its tiles. The quick menu uses it too, so both docks are the same size.
    int[] dockBox(int tiles) {
        int h = tileH() + 30;
        int w = dockFit() ? Math.min(1800, Math.max(1, tiles) * tileW() + 30) : 1720; // 1800 leaves room for six full tiles
        return new int[] {(1920 - w) / 2, 910 - h, w, h};
    }

    // The dock's place. A change of width glides smoothly, always around the centre.
    void layoutDock(boolean animate) {
        boolean tiles = dockTiles();
        // Separate tiles: the dock spans the screen and its tiles end at y 950. The side padding leaves room for
        // exactly dockVisible() tiles and clips the next one away.
        int[] box = tiles ? new int[] {0, 935 - tileH(), 1920, tileH() + 30} : dockBox(drawn.size()); // an empty dock still shows its plus tile
        glass.transparent = tiles;
        glass.invalidate();
        if (tiles) {
            int side = (px(1920) - dockVisible() * dockStepPx()) / 2;
            dockScroller.setPadding(side, 0, side, 0);
            dockScroller.setClipToPadding(true);
            dockRow.setPadding(0, px(15), 0, px(15)); // room for a focused tile to grow, inside the clip
        } else {
            dockScroller.setPadding(px(15), px(15), px(15), px(15));
            dockScroller.setClipToPadding(false);
            dockRow.setPadding(0, 0, 0, 0);
        }
        moveHint.setLayoutParams(at(0, box[1] + box[3] + 24, 1920, -2));
        boolean labelShown = !look.labelsOnFocus() && !look.labelsNever();
        int arrowY = box[1] + 15, arrowH = labelShown ? tileH() - 60 : tileH(); // level with the icon, not the name
        arrowLeft.setLayoutParams(at(10, arrowY, 50, arrowH));
        arrowRight.setLayoutParams(at(1860, arrowY, 50, arrowH));
        updateArrows();
        final FrameLayout.LayoutParams to = at(box[0], box[1], box[2], box[3]);
        if (dockAnim != null) dockAnim.cancel();
        final FrameLayout.LayoutParams now = (FrameLayout.LayoutParams) glass.getLayoutParams();
        if (!animate || glass.getWidth() == 0 || (now.width == to.width && now.leftMargin == to.leftMargin && now.height == to.height)) {
            glass.setLayoutParams(to);
            return;
        }
        final int fromWidth = now.width;
        dockAnim = ValueAnimator.ofFloat(0f, 1f);
        dockAnim.setDuration(260);
        dockAnim.setInterpolator(move.smooth);
        dockAnim.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glass.getLayoutParams();
            int width = Math.round(fromWidth + (to.width - fromWidth) * f);
            lp.width = width;
            lp.leftMargin = Math.round((px(1920) - width) / 2f); // width is in real pixels, so the centre is too
            lp.topMargin = to.topMargin;
            lp.height = to.height;
            glass.setLayoutParams(lp);
        });
        dockAnim.start();
    }

    // Left of the first tile and right of the last one stay on the dock. Only Up leads to the buttons above.
    void fixDockEdges() {
        int n = dockRow.getChildCount();
        for (int i = 0; i < n; i++) {
            View v = dockRow.getChildAt(i);
            if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
            v.setNextFocusLeftId(i == 0 ? v.getId() : View.NO_ID);
            v.setNextFocusRightId(i == n - 1 ? v.getId() : View.NO_ID);
        }
    }

    // The apps opened from FireFrame, latest first, for the "Recently used" row of the app drawer.
    void noteRecent(String p) {
        List<String> r = new ArrayList<>();
        for (String x : prefs.getString("recent_apps", "").split(",")) if (!x.isEmpty() && !x.equals(p)) r.add(x);
        r.add(0, p);
        if (r.size() > 12) r = r.subList(0, 12);
        prefs.edit().putString("recent_apps", TextUtils.join(",", r)).apply();
    }

    void launch(final String p, String label) {
        noteRecent(p);
        // The Appstore's screens are Amazon's launcher on Fire OS 7: leave them alone until Home.
        if (p.equals(Takeover.APPSTORE)) {
            FireFrameApp.takeover(ctx).pause(false);
            startApp(p);
            return;
        }
        // On the overlay, in the 5 seconds after Home, only Amazon's launcher can open apps right away.
        if (!host.launchThroughAmazon(label, () -> startApp(p))) startApp(p);
    }

    void startApp(String p) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(p);
        if (i == null) i = pm.getLaunchIntentForPackage(p);
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            showCaption(L.t("Couldn't open that app"));
        }
    }

    // ---- Tiles ----

    View tile(final String p, String label, int w, int h, final int where, final String folder) {
        FrameLayout t = focusTile(32, 1.04f);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(ctx);
        String logo = colorIcons() ? null : LOGOS.get(p);
        if (logo != null) {
            icon.setImageBitmap(logo(logo));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            col.addView(icon, new LinearLayout.LayoutParams(px(150), px(78)));
        } else if (colorIcons()) { // the app's own icon, uncropped and in colour, as big as the tile allows
            try { icon.setImageDrawable(pm.getApplicationIcon(p)); } catch (PackageManager.NameNotFoundException ignored) {}
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            col.addView(icon, new LinearLayout.LayoutParams(px(w - 48), px(h - 84)));
        } else {
            try { icon.setImageDrawable(pm.getApplicationIcon(p)); } catch (PackageManager.NameNotFoundException ignored) {}
            icon.setColorFilter(grey());
            icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            rounded(icon, 20);
            col.addView(icon, new LinearLayout.LayoutParams(px(82), px(82)));
        }
        TextView name = new TextView(ctx);
        style(name, 32, medium);
        name.setSingleLine();
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setText(label);
        name.setGravity(Gravity.CENTER);
        name.setMaxWidth(px(w - 36));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
        nlp.topMargin = px(22);
        col.addView(name, nlp);
        t.addView(col, new FrameLayout.LayoutParams(-1, -1));
        if (where == DOCK) {
            if (look.labelsOnFocus()) { // the name shows only while the tile is selected, and the icon fills the room
                t.setTag(new Reveal(name, icon));
            } else if (look.labelsNever()) {
                name.setVisibility(View.GONE);
                icon.setScaleX(HIDDEN_LABEL_SCALE);
                icon.setScaleY(HIDDEN_LABEL_SCALE);
            }
        } else if ("off".equals(options.get(Options.DRAWER_LABELS))) {
            name.setVisibility(View.GONE); // app drawer, folders and pickers
        }

        t.setOnClickListener(v -> {
            if (where == PICK) { // choosing apps for a folder: this one goes in
                folders.pickApp(p, folder);
                return;
            }
            if (where == FOLDER) closeLayer(); // the folder closes as the app opens
            launch(p, label);
        });
        t.setOnLongClickListener(v -> {
            if (where == DOCK) move.startMove(v); // holding a dock tile picks it up
            else if (where != PICK) appMenu(v, p, where, folder);
            return true;
        });
        t.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_MENU) return false;
            if (e.getAction() == KeyEvent.ACTION_UP && where == DOCK) move.startMove(v); // Menu does what holding OK does
            else if (e.getAction() == KeyEvent.ACTION_UP && where != PICK) appMenu(v, p, where, folder);
            return true;
        });
        return t;
    }

    static final float HIDDEN_LABEL_SCALE = 1.2f; // the icon grows a little when there is no name under it

    // "Labels: Only when selected". An unselected tile shows just its icon, a little larger and in the middle of
    // the tile; the selected one moves its icon up and smaller and fades its name in underneath.
    class Reveal {
        final View name, icon;
        final float shift;

        Reveal(View name, View icon) {
            this.name = name;
            this.icon = icon;
            this.shift = px(29); // half the room the name takes: the icon is moved down by this to sit in the middle
            set(false, false);
        }

        void set(boolean selected, boolean animate) {
            float a = selected ? 1f : 0f, y = selected ? 0f : shift, k = selected ? 1f : HIDDEN_LABEL_SCALE;
            if (!animate) {
                name.setAlpha(a);
                icon.setTranslationY(y);
                icon.setScaleX(k);
                icon.setScaleY(k);
                return;
            }
            name.animate().alpha(a).setDuration(selected ? 220 : 120).setStartDelay(selected ? 60 : 0).start();
            icon.animate().translationY(y).scaleX(k).scaleY(k).setDuration(220).setInterpolator(ease).start();
        }
    }

    ColorMatrixColorFilter grey() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0);
        return new ColorMatrixColorFilter(m);
    }

    View textTile(String text, int w, int h) {
        FrameLayout t = focusTile(32, 1.04f);
        TextView label = new TextView(ctx);
        style(label, 32, medium);
        label.setText(text);
        label.setGravity(Gravity.CENTER);
        t.addView(label, new FrameLayout.LayoutParams(-1, -1));
        return t;
    }

    // A thin plus, centred in its tile: the way to add apps to an open folder.
    class PlusView extends View {
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        PlusView(Context c) {
            super(c);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(2, px(4)));
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(getWidth(), getHeight()) * 0.4f;
            c.drawLine(cx - r, cy, cx + r, cy, stroke);
            c.drawLine(cx, cy - r, cx, cy + r, stroke);
        }
    }

    View plusTile() {
        FrameLayout t = focusTile(32, 1.04f);
        t.addView(new PlusView(ctx), new FrameLayout.LayoutParams(px(56), px(56), Gravity.CENTER));
        return t;
    }

    // A focusable tile: a soft glass pill fades in behind it and it lifts slightly when focused.
    FrameLayout focusTile(int radius, final float lift) {
        final FrameLayout t = new FrameLayout(ctx);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true); // TVs have no touch; this just lets focus land after adb or a reboot
        t.setClickable(true);
        // The pill is the tile's background, so it never changes the tile's size.
        final GradientDrawable pill = new GradientDrawable();
        pill.setColor(0x33FFFFFF);
        pill.setCornerRadius(px(radius));
        pill.setAlpha(0);
        t.setBackground(pill);
        final ObjectAnimator[] fading = new ObjectAnimator[1];
        t.setOnFocusChangeListener((v, has) -> {
            if (has && t.getParent() == dockRow) lastDock = dockRow.indexOfChild(t);
            // The old highlight fades out quickly and the new one comes in just after, so two neighbours
            // are never lit at the same time.
            if (fading[0] != null) fading[0].cancel(); // a delayed fade-in must not outlive a quick focus change
            Object nm = t.getTag(); // a dock tile whose name shows only when it is selected
            if (nm instanceof Reveal) ((Reveal) nm).set(has, !(snap || !isShown()));
            if (snap || !isShown()) { // out of sight, or put in place by onShown: no fade
                pill.setAlpha(has ? 255 : 0);
                t.animate().cancel();
                t.setScaleX(has ? lift : 1);
                t.setScaleY(has ? lift : 1);
                return;
            }
            ObjectAnimator fade = ObjectAnimator.ofInt(pill, "alpha", pill.getAlpha(), has ? 255 : 0);
            fade.setDuration(has ? 140 : 70);
            fade.setStartDelay(has ? 60 : 0);
            fade.start();
            fading[0] = fade;
            t.animate().scaleX(has ? lift : 1).scaleY(has ? lift : 1).setDuration(has ? 180 : 100).setInterpolator(ease).start();
        });
        return t;
    }

    View addIcon(String asset, int x, View.OnClickListener click) {
        ImageView img = new ImageView(ctx);
        img.setImageBitmap(bitmap("ui/" + asset + ".png"));
        return addIconView(img, x, click);
    }

    View addIconView(View content, int x, View.OnClickListener click) {
        FrameLayout b = focusTile(38, 1.1f);
        b.setId(View.generateViewId());
        b.addView(content, new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER));
        b.setOnClickListener(click);
        base.addView(b, at(x, 56, 76, 76));
        return b;
    }

    // Left of the first button and right of the last one (the night mode button comes and goes) stay in the row.
    void fixTopFocus() {
        View first = null, last = null;
        for (View v : new View[] {moonBtn, imageBtn, gridBtn, settingsBtn}) {
            v.setNextFocusLeftId(View.NO_ID);
            v.setNextFocusRightId(View.NO_ID);
            if (v.getVisibility() == View.VISIBLE) {
                if (first == null) first = v;
                last = v;
            }
        }
        if (first != null) first.setNextFocusLeftId(first.getId());
        if (last != null) last.setNextFocusRightId(last.getId());
    }

    Bitmap logo(String name) {
        Bitmap b = logoCache.get(name);
        if (b == null) logoCache.put(name, b = bitmap("logos/" + name + ".png"));
        return b;
    }

    // ---- Menus and the app drawer ----

    interface Pick { void pick(int i); }

    void appMenu(final View anchor, final String p, int where, final String folder) {
        final List<String> items = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        final boolean onDock = drawn.contains(p);
        if (where == DOCK) {
            items.add(L.t("Remove from Home"));
            actions.add(() -> removeFromDock(p));
        } else if (where == FOLDER) {
            items.add(L.t("Take out of folder"));
            actions.add(() -> folders.takeOut(p, folder));
        } else {
            items.add(L.t(onDock ? "Remove from Home" : "Add to Home"));
            actions.add(() -> {
                if (onDock) {
                    dock.removeFromDock(p);
                    buildDock();
                    showCaption(L.t("Removed from Home"));
                    return;
                }
                folders.addToDockAndMove(p);
            });
        }
        if (where != FOLDER) {
            items.add(L.t("Create folder"));
            actions.add(() -> folders.createFolder(p));
        }
        if (where != DOCK) {
            items.add(L.t("App info"));
            actions.add(() -> start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + p))));
        }
        if (canUninstall(p)) {
            items.add(L.t("Uninstall"));
            actions.add(() -> uninstall(p));
        }
        items.add(L.t("Hide app"));
        actions.add(() -> hideApp(p));
        startWiggle(anchor);
        menu(anchor, items.toArray(new String[0]), which -> actions.get(which).run());
    }

    // ---- Dock and folders ----

    // Like the iPhone's home screen when you hold an icon: the tiles around it wiggle while its menu is open.
    void startWiggle(View anchor) {
        startWiggle(anchor, null);
    }

    void startWiggle(View anchor, View skip) {
        stopWiggle();
        if (!(anchor.getParent() instanceof ViewGroup)) return;
        ViewGroup row = (ViewGroup) anchor.getParent();
        java.util.Random random = new java.util.Random();
        for (int i = 0; i < row.getChildCount(); i++) {
            View tile = row.getChildAt(i);
            if (tile == skip || !(tile instanceof FrameLayout)) continue; // headers like "Recently used" stay still
            // The icon and the name wiggle, not the soft pill behind them: that's the tile's first child.
            View target = tile instanceof FrameLayout && ((FrameLayout) tile).getChildCount() > 0 ? ((FrameLayout) tile).getChildAt(0) : tile;
            ObjectAnimator a = ObjectAnimator.ofFloat(target, View.ROTATION, -2.0f, 2.0f);
            a.setDuration(110 + random.nextInt(50));
            a.setRepeatCount(ObjectAnimator.INFINITE);
            a.setRepeatMode(ObjectAnimator.REVERSE);
            a.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
            a.setCurrentPlayTime(random.nextInt(110)); // so they don't all swing together
            a.start();
            wiggles.add(a);
            wiggling.add(target);
        }
    }

    void stopWiggle() {
        for (ObjectAnimator a : wiggles) a.cancel();
        for (View v : wiggling) v.setRotation(0);
        wiggles.clear();
        wiggling.clear();
    }

    void focusDock(int at) {
        if (at >= 0 && at < dockRow.getChildCount()) dockRow.getChildAt(at).requestFocus();
    }

    boolean canUninstall(String p) {
        return !p.equals(ctx.getPackageName()) && !p.equals(Takeover.AMAZON_HOME) && !isSystem(p);
    }

    // The standard Android dialog asks for the OK.
    void uninstall(String p) {
        if (!start(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + p)))) showCaption(L.t("Couldn't open that app"));
    }

    // Takes the app out of FireFrame's lists only. Its dock and folder places stay saved, so it comes back there.
    void hideApp(String p) {
        dock.hide(p);
        while (!layers.isEmpty()) closeLayer(); // the drawer or folder it was opened from
        buildDock();
        showCaption(L.t("App hidden"));
    }

    // The hidden apps, as the grid of them shows: the installed ones only.
    Map<String, String> hiddenMap() {
        Map<String, String> all = installedAll(), out = new LinkedHashMap<>();
        for (Map.Entry<String, String> a : all.entrySet()) if (dock.isHidden(a.getKey())) out.put(a.getKey(), a.getValue());
        return out;
    }

    void openHidden(View anchor) {
        Map<String, String> hidden = hiddenMap();
        if (hidden.isEmpty()) { // checked before anything opens, so the toast shows over the settings
            Toast.makeText(ctx, L.t("No hidden apps"), Toast.LENGTH_SHORT).show();
            return;
        }
        showGrid(L.t("Hidden apps"), L.t("Press OK on an app to show it again"), hidden, PICK, HIDDEN_TOKEN, anchor);
    }

    // Remove from Home, from the dock tile itself: the focus stays where the tile was.
    void removeFromDock(String p) {
        int i = drawn.indexOf(p);
        if (i < 0) return;
        dock.removeFromDock(p);
        buildDock();
        focusDock(Math.min(i, drawn.size() - 1));
    }

    void openSettingsMenu(final View anchor) {
        boolean amazon = isInstalled(Takeover.AMAZON_HOME);
        final List<String> items = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        items.add(L.t("FireFrame settings"));
        actions.add(() -> settings.openSettings(anchor));
        items.add(L.t(amazon ? "Fire TV settings" : "TV settings"));
        actions.add(() -> {
            FireFrameApp.takeover(ctx).pause(true);
            // Amazon's own settings screen. Settings.ACTION_SETTINGS goes through Amazon's home screen on Fire OS 7 and 8.
            if (!start(new Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_SETTINGS")
                    .setPackage(Takeover.AMAZON_HOME))) start(new Intent(Settings.ACTION_SETTINGS));
        });
        if (amazon) {
            items.add(L.t("Amazon home screen"));
            actions.add(() -> {
                FireFrameApp.takeover(ctx).pause(false);
                Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setPackage(Takeover.AMAZON_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (!start(home)) showCaption(L.t("Amazon's home screen isn't available"));
                else host.finish();
            });
        }
        final String update = Updater.available(ctx);
        if (update != null) {
            items.add(String.format(L.t("Update to FireFrame %s"), update));
            actions.add(() -> {
                showCaption(String.format(L.t("Downloading FireFrame %s…"), update));
                Updater.install(ctx, () -> showCaption(L.t("Couldn't download the update. Check the Wi-Fi and try again.")));
            });
        }
        menu(anchor, items.toArray(new String[0]), which -> actions.get(which).run());
    }

    boolean start(Intent i) {
        try {
            ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    boolean isInstalled(String p) {
        try { pm.getPackageInfo(p, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    // A small glass menu by the anchor. Back closes it.
    void menu(View anchor, String[] items, final Pick pick) {
        FrameLayout layer = new FrameLayout(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0202024);
        bg.setCornerRadius(px(30));
        box.setBackground(bg);
        box.setPadding(px(10), px(10), px(10), px(10));
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int which = i;
            FrameLayout row = focusTile(22, 1f);
            TextView t = new TextView(ctx);
            style(t, 28, medium);
            t.setText(items[i]);
            t.setPadding(px(28), px(18), px(48), px(18));
            row.addView(t, new FrameLayout.LayoutParams(-2, -2));
            row.setOnClickListener(v -> { closeLayer(); pick.pick(which); });
            box.addView(row, new LinearLayout.LayoutParams(-1, -2));
            if (first == null) first = row;
        }
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int[] loc = new int[2];
        anchor.getLocationInWindow(loc);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2);
        lp.leftMargin = Math.max(px(40), Math.min(loc[0], screenW - box.getMeasuredWidth() - px(40)));
        int below = loc[1] + anchor.getHeight() + px(16);
        lp.topMargin = below + box.getMeasuredHeight() < screenH - px(40) ? below : loc[1] - box.getMeasuredHeight() - px(16);
        layer.addView(box, lp);
        openLayer(layer, anchor, first);
    }

    void openDrawer(View anchor) {
        showGrid(L.t("Apps"), L.t("Hold OK or press Menu to add an app to Home"), installed(), DRAWER, null, anchor);
    }

    View gridTile(GridLayout grid, String p, String label, int where, String folder) {
        View t = tile(p, label, 270, 196, where, folder);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = px(270);
        lp.height = px(196);
        lp.setMargins(px(5), px(5), px(5), px(5));
        grid.addView(t, lp);
        return t;
    }

    // A line of small text across the whole grid, to name a group of apps.
    void gridHeader(GridLayout grid, String text) {
        TextView h = new TextView(ctx);
        style(h, 24, medium);
        h.setAlpha(0.6f);
        h.setText(text);
        h.setPadding(px(10), px(14), 0, px(4));
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 6));
        lp.width = px(1650);
        grid.addView(h, lp);
    }

    // A full screen grid of apps: the app drawer, or the inside of a folder.
    void showGrid(String titleText, String hintText, Map<String, String> apps, int where, String folder, View anchor) {
        FrameLayout layer = new FrameLayout(ctx);
        layer.addView(new GlassView(this, 0, 0xA6000000), new FrameLayout.LayoutParams(-1, -1));
        TextView title = new TextView(ctx);
        style(title, 48, semibold);
        title.setText(titleText);
        layer.addView(title, at(140, 64, -2, -2));
        TextView hint = new TextView(ctx);
        style(hint, 24, medium);
        hint.setAlpha(0.6f);
        hint.setText(hintText);
        layer.addView(hint, at(140, 136, -2, -2));

        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.setPadding(px(110), px(20), px(110), px(80));
        GridLayout grid = new GridLayout(ctx);
        grid.setClipChildren(false);
        grid.setColumnCount(6);
        View first = null;
        List<String> recent = new ArrayList<>();
        if (where == DRAWER && "on".equals(options.get(Options.RECENT))) {
            for (String r : prefs.getString("recent_apps", "").split(",")) if (apps.containsKey(r) && recent.size() < 6) recent.add(r);
        }
        if (!recent.isEmpty()) gridHeader(grid, L.t("Recently used"));
        for (String r : recent) {
            View t = gridTile(grid, r, apps.get(r), where, folder);
            if (first == null) first = t;
        }
        if (!recent.isEmpty()) gridHeader(grid, L.t("All apps"));
        for (Map.Entry<String, String> a : apps.entrySet()) {
            View t = gridTile(grid, a.getKey(), a.getValue(), where, folder);
            if (first == null) first = t;
        }
        if (where == FOLDER) { // the way to put more apps in
            View add = plusTile();
            add.setOnClickListener(v -> folders.openPicker(folder, v));
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = px(270);
            lp.height = px(196);
            lp.setMargins(px(5), px(5), px(5), px(5));
            grid.addView(add, lp);
            if (first == null) first = add;
        }
        sv.addView(grid);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-1, -1);
        slp.topMargin = px(190);
        layer.addView(sv, slp);
        openLayer(layer, anchor, first);
    }

    // Layers stack over the home screen; only the top one can take focus.
    void openLayer(ViewGroup layer, View returnFocus, View focus) {
        layer.setTag(returnFocus);
        layer.setClickable(true);
        top().setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        layers.add(layer);
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        nightScrim.bringToFront();
        layer.setAlpha(0);
        layer.animate().alpha(1).setDuration(140).start();
        if (focus != null) focus.requestFocus();
    }

    void closeLayer() {
        stopWiggle();
        ViewGroup layer = layers.remove(layers.size() - 1);
        if (layer == hud.hudLayer) { // the quick menu was closed (Back, or Home): Amazon's menu under it goes too
            hud.hudLayer = null;
            host.quickMenuClosed(QuickMenu.HUD_CLOSED);
        }
        root.removeView(layer);
        top().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        View back = (View) layer.getTag();
        if (back != null && back.isAttachedToWindow()) back.requestFocus();
        else if (layers.isEmpty() && dockRow.getChildCount() > 0) dockRow.getChildAt(0).requestFocus();
        if (layers.isEmpty()) { // the settings are closed: the update rows start again from the version
            settings.pageRedraws.clear();
            settings.checkStatus = settings.installStatus = null;
        }
        if (layers.isEmpty() && appsChanged) buildDock();
        if (layers.isEmpty()) host.menusClosed();
    }

    ViewGroup top() {
        return layers.isEmpty() ? base : layers.get(layers.size() - 1);
    }

    // ---- Helpers ----

    void showCaption(String text) {
        caption.setText(text);
        caption.animate().cancel();
        caption.animate().alpha(1).setDuration(160).withEndAction(() ->
                caption.animate().alpha(0).setStartDelay(2600).setDuration(400).start()).start();
    }

    Bitmap bitmap(String asset) {
        try (InputStream in = ctx.getAssets().open(asset)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        }
    }

    void rounded(View v, final int radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), px(radius));
            }
        });
        v.setClipToOutline(true);
    }

    void style(TextView t, float size, Typeface face) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(face);
        t.setTextColor(0xFFFFFFFF);
        t.setIncludeFontPadding(false);
    }

    FrameLayout.LayoutParams at(int x, int y, int w, int h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w < 0 ? w : px(w), h < 0 ? h : px(h));
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = px(x);
        lp.topMargin = px(y);
        return lp;
    }

    int px(float v) {
        return Math.round(v * s);
    }
}
