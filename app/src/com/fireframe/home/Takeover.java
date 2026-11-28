package com.fireframe.home;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

// The Home takeover: when the Amazon home screen comes to the front, Cover it with the Overlay and open the App
// screen behind it, except during a Pause. One per process (FireFrameApp.takeover). The accessibility service
// (Fire OS 7/8) and the logcat watcher (Fire OS 6) only turn what they see into these events; the rules, the
// Pause and the Overlay's lifecycle are all here. Plain Java, so test.sh checks it.
//
// Call it on the main thread only. The running service plugs its Overlay window in; with none plugged in, a
// Cover only opens the App screen.
final class Takeover {
    static final String AMAZON_HOME = "com.amazon.tv.launcher";
    // Amazon's Appstore. On Fire OS 7 its screens are drawn by Amazon's launcher, so it keeps a Pause.
    static final String APPSTORE = "com.amazon.venezia";
    private static final long PAUSE_MS = 10 * 60 * 1000;
    // FireFrame opening the Amazon home screen itself looks like Home for this long.
    private static final long IGNORE_HOME_MS = 2000;
    // Another app came to the front: the Overlay keeps covering this long, until that app has drawn.
    private static final long HAND_OVER_MS = 600;
    // Windows that pop up over whatever is in front without replacing it.
    private static final Set<String> IGNORED = new HashSet<>(Arrays.asList(
            "android", "com.android.systemui", "com.amazon.tv.ime"));

    // The Overlay window. The service that owns it plugs it in.
    interface Window {
        // Adds the window to the screen if it isn't yet. Can fail (the service is being turned off and on, or
        // there is no overlay permission): false then.
        boolean attach();
        void setShown(boolean shown);
        // The Overlay has been shown (again): catch up on settings, and with reset go back to the Dock.
        void onShown(boolean reset);
        void setFocusable(boolean focusable);
        // Whether a menu is open on the Overlay.
        boolean menusOpen();
        void later(Runnable r, long delayMs);
        void cancel(Runnable r);
    }

    // What a Cover needs from the rest of FireFrame.
    interface Device {
        boolean amazonBlockOff(); // the amazon_block Setting is off: the Amazon home screen is left alone
        boolean crashGuardOn();
        void openAppScreen();
        void sayCrashGuard();     // tells the user FireFrame is paused by the Crash guard
    }

    interface Clock { long now(); } // milliseconds, never going backwards

    private final String ownPackage;
    private final Clock clock;
    private final Device device;

    // The Pause. "Amazon home screen" and "Fire TV settings" in FireFrame's settings menu start one, and Covering
    // waits until Home is pressed, another app opens, or 10 minutes pass. Fire TV's settings pass through
    // Amazon's launcher, so it doesn't end a Pause for settings; leaving settings for Amazon's HomeActivity does.
    private long pausedUntil, ignoreHomeUntil;
    private boolean forSettings, settingsShown;
    private boolean amazonHomeInFront; // as last seen: Amazon's HomeActivity is in front
    // For Boot start: the last app seen in front (null while none has been), and whether it was the Amazon
    // home screen, as a Cover sees it (Amazon's launcher, but not Fire TV's settings screens inside it).
    private String lastInFront;
    private boolean lastWasAmazonHome;
    private boolean seenLive; // inFront has been heard: anything from before listening is older, and ignored

    // The Overlay, while a window is plugged in.
    private Window window;
    private boolean showing, focusable, hideWhenMenusClose;
    private boolean guardSaid; // the Crash guard message is said once per service run
    private final Runnable hideNow = this::hide;

    Takeover(String ownPackage, Clock clock, Device device) {
        this.ownPackage = ownPackage;
        this.clock = clock;
        this.device = device;
    }

    // ---- The running service's window ----

    void plug(Window w) {
        unplug(window);
        window = w;
        showing = focusable = hideWhenMenusClose = guardSaid = false;
        w.attach(); // the window stays attached and hidden, so showing it is instant, even the first time
    }

    // The service is stopping. It takes its window off the screen itself.
    void unplug(Window w) {
        if (w == null || w != window) return;
        w.cancel(hideNow);
        window = null;
        showing = focusable = hideWhenMenusClose = false;
    }

    // ---- What the services see ----

    // An activity or window came to the front: pkg is its package, cls its class (full or as logcat writes it).
    void inFront(String pkg, String cls) {
        remember(pkg, cls);
        seenLive = true;
        amazonHomeInFront = pkg.equals(AMAZON_HOME) && cls.contains("HomeActivity");
        if (pkg.equals(AMAZON_HOME)) {
            // Fire TV's settings screens live in Amazon's launcher: never Cover them.
            if (cls.contains("Settings")) {
                if (forSettings) settingsShown = true;
                return;
            }
            if (settingsShown && amazonHomeInFront) pausedUntil = 0; // Back out of settings
            cover();
        } else if (!IGNORED.contains(pkg) && !pkg.equals(ownPackage)) {
            if (!keepsPause(pkg)) pausedUntil = 0; // another app opened
            if (showing) {
                // Let the app have the remote now, but keep covering until it has drawn its first frame.
                setFocusable(false);
                window.later(hideNow, HAND_OVER_MS);
            }
        }
    }

    // The same, but only remembered for Boot start: nothing is Covered and no Pause ends. For what was in front
    // before anything was listening (the Fire OS 6 event log's backlog at boot). Ignored once inFront has been
    // heard: that is newer.
    void seenInFront(String pkg, String cls) {
        if (!seenLive) remember(pkg, cls);
    }

    private void remember(String pkg, String cls) {
        if (IGNORED.contains(pkg)) return; // pops up over what is in front, which stays in front
        lastInFront = pkg;
        lastWasAmazonHome = pkg.equals(AMAZON_HOME) && !cls.contains("Settings");
    }

    void homePressed() {
        // FireFrame opening the Amazon home screen itself is heard as Home too: that isn't Home.
        if (clock.now() < ignoreHomeUntil) return;
        pausedUntil = 0;
        cover();
    }

    // Back while Amazon's HomeActivity is in front (e.g. after "Amazon home screen"): back to FireFrame. Many
    // remotes talking over HDMI-CEC have no Home button that reaches the TV.
    void backPressed() {
        if (!amazonHomeInFront) return;
        pausedUntil = 0;
        cover();
    }

    // ---- What the App screen and the Overlay tell it ----

    void appScreenResumed() {
        pausedUntil = 0;
    }

    // The App screen is in front and drawn: the Overlay can go, unless a menu is open on it.
    void appScreenDrawn() {
        if (!showing) return;
        if (window.menusOpen()) hideWhenMenusClose = true;
        else hide();
    }

    void menusClosed() {
        if (hideWhenMenusClose) hide();
    }

    // Starts a Pause, for Fire TV's settings or not, and steps the Overlay aside.
    void pause(boolean forSettings) {
        long now = clock.now();
        pausedUntil = now + PAUSE_MS;
        ignoreHomeUntil = now + IGNORE_HOME_MS;
        this.forSettings = forSettings;
        settingsShown = false;
        hide();
    }

    // ---- The Quick menu, on the accessibility service ----

    // Shows the Overlay as it is, for the Quick menu to open on. False if there is no window to show.
    boolean showForQuickMenu() {
        return show(false);
    }

    // Gives the remote back to what is under the Overlay, which stays on screen.
    void unfocus() {
        setFocusable(false);
    }

    void hideAfter(long delayMs) {
        if (window != null) window.later(hideNow, delayMs);
    }

    void hide() {
        if (window == null || !showing) return;
        window.cancel(hideNow);
        showing = hideWhenMenusClose = false;
        window.setShown(false);
        setFocusable(false);
    }

    // ---- Queries ----

    boolean overlayShowing() {
        return showing;
    }

    boolean paused() {
        return clock.now() < pausedUntil;
    }

    // Boot start: whether FireFrame may open itself now the TV has started up, or after an update (updated).
    // Never while the Crash guard is on. After an update, whatever is in front; otherwise only over the Amazon
    // home screen, or when nothing has been seen in front yet: it never jumps over an app the user opened.
    boolean mayBootStart(boolean updated) {
        if (device.crashGuardOn()) return false;
        return updated || lastInFront == null || lastWasAmazonHome;
    }

    // ---- Inside ----

    private static boolean isSettingsPackage(String p) {
        return p.startsWith("com.amazon.tv.settings") || p.equals("com.android.settings");
    }

    // Apps that show up during a Pause without ending it: settings, and the Appstore behind Amazon's launcher.
    private static boolean keepsPause(String p) {
        return isSettingsPackage(p) || p.equals(APPSTORE);
    }

    // The Amazon home screen came to the front: Cover it and open the App screen.
    private void cover() {
        if (device.amazonBlockOff()) return;
        if (device.crashGuardOn()) {
            // The Amazon home screen stays on screen. Say so once, so it isn't a mystery.
            if (!guardSaid) {
                guardSaid = true;
                device.sayCrashGuard();
            }
            return;
        }
        if (paused()) return;
        show(true);
        device.openAppScreen(); // even with no Overlay: then the App screen comes up after Fire OS's 5 seconds
    }

    // reset: back to the Dock, menus closed, if the Overlay wasn't showing already (Home again).
    private boolean show(boolean reset) {
        if (window == null || !window.attach()) return false;
        window.cancel(hideNow);
        boolean appearing = !showing;
        if (appearing) {
            showing = true;
            hideWhenMenusClose = false;
            window.setShown(true);
        }
        setFocusable(true);
        window.onShown(reset && appearing);
        return true;
    }

    private void setFocusable(boolean f) {
        if (window == null || focusable == f) return;
        focusable = f;
        window.setFocusable(f);
    }
}
