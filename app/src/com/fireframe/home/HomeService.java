package com.fireframe.home;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

// Fire TV won't let another app be the home screen, and Amazon's launcher can't be turned off.
// So this service keeps Amazon's home screen out of sight:
//  1. As soon as Amazon's launcher opens (Home, or leaving an app) it shows FireFrame as an overlay
//     window. Overlays aren't held back the way app launches are.
//  2. It opens the FireFrame app too, which Fire OS holds back for 5 seconds after Home. When the app
//     has drawn, the overlay steps aside. Same screen, so the swap can't be seen.
//  3. An app picked on the overlay in those 5 seconds would be held back too. So FireFrame presses
//     that app's tile on Amazon's launcher, hidden behind the overlay: Amazon's launches aren't held.
public class HomeService extends AccessibilityService {
    // Amazon's menu for a long press on Home (profiles, apps, sleep, mirroring, settings).
    static final String HUD_PACKAGE = "com.amazon.tv.settings.v2";

    WindowManager wm;
    HomeScreen overlay;
    OverlayWindow window;
    Takeover takeover;
    Night night;
    View veil; // Night mode over other apps: attached only while it is night and Also in other apps is on
    boolean hudOpen;
    long hudClosedUntil; // while closing, Amazon's menu must not bring ours up again
    // Amazon's launcher sends this, unguarded, from its own goHome. It can reach us a little before the
    // launcher's window has drawn, so we cover sooner than the accessibility event alone would let us.
    final BroadcastReceiver homePressed = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            takeover.homePressed();
        }
    };

    // The veil over other apps follows Night: checked on the minute, so it follows the schedule while no home screen
    // is in front, and at once when Night tells of a moon press or a night Setting change.
    final Night.Listener nightChanged = this::applyNightVeil;
    final Handler nightTimer = new Handler(Looper.getMainLooper());
    final Runnable nightTick = new Runnable() {
        @Override public void run() {
            applyNightVeil();
            nightTimer.removeCallbacks(this);
            nightTimer.postDelayed(this, 60000 - System.currentTimeMillis() % 60000);
        }
    };

    void applyNightVeil() {
        setNightVeil(night.state(System.currentTimeMillis()).otherAppsAlpha());
    }

    // Dims the whole screen, other apps included, while night mode is on for them. Not attached at all otherwise,
    // so it costs nothing outside the night. Only added once the overlay's window is, so it sits above it.
    void setNightVeil(float alpha) {
        if (overlay == null) return;
        if (alpha <= 0) {
            if (veil != null) {
                try { wm.removeViewImmediate(veil); } catch (RuntimeException e) { /* already gone */ }
            }
            veil = null;
            return;
        }
        if (veil == null) {
            if (!window.attached()) return; // added on a later minute, once the overlay's window is
            View v = new View(this);
            v.setBackgroundColor(Night.VEIL_COLOR);
            v.setAlpha(alpha);
            WindowManager.LayoutParams vlp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT);
            try { wm.addView(v, vlp); } catch (RuntimeException e) { return; } // tried again on the next night tick
            veil = v;
        }
        veil.setAlpha(alpha);
    }

    @Override
    protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        takeover = FireFrameApp.takeover(this);
        overlay = new HomeScreen(this, new HomeScreen.Host() {
            @Override public boolean isAppScreen() { return false; }
            @Override public void quickMenuClosed(int which) { closeHud(which); }
            @Override public void menusClosed() { takeover.menusClosed(); }
            // On the Overlay, in the 5 seconds after Home, only Amazon's launcher can open apps right away.
            @Override public boolean launchThroughAmazon(String label, Runnable otherwise) {
                HomeService.this.launchThroughAmazon(label, otherwise, 0);
                return true;
            }
            @Override public void finish() {}
        });
        window = OverlayWindow.accessibility(this, overlay);
        takeover.plug(window); // attaches the overlay's window: the veil goes above it
        night = FireFrameApp.night(this);
        night.listen(nightChanged);
        nightTick.run();
        registerReceiver(homePressed, new IntentFilter("com.amazon.tv.launcher.HOME_PRESSED"));
    }

    @Override
    public boolean onUnbind(Intent intent) {
        unregisterReceiver(homePressed);
        night.unlisten(nightChanged);
        nightTimer.removeCallbacks(nightTick);
        setNightVeil(0);
        takeover.unplug(window);
        window.detach();
        return super.onUnbind(intent);
    }

    // The Quick menu is a Beta Setting: off unless chosen.
    private boolean quickMenuOn() {
        return "on".equals(PrefsStore.options(this).get(Options.QUICK_MENU));
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        // Amazon's menu window is listed as soon as it is added, before its content draws: earlier than window-state.
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (hudOpen || !quickMenuOn() || FireFrameApp.crashGuardOn(this)) return;
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo root = w.getRoot();
                // The settings app has other screens too: only the quick menu has the clock id (needs flagReportViewIds).
                if (root != null && HUD_PACKAGE.contentEquals(root.getPackageName())
                        && !root.findAccessibilityNodeInfosByViewId(HUD_PACKAGE + ":id/hud_clock_hours").isEmpty()) {
                    openHud();
                    return;
                }
            }
            return;
        }
        CharSequence pkg = e.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (p.equals(HUD_PACKAGE) && quickMenuOn()) {
            // Amazon's long-Home menu: cover it with FireFrame's own. With the quick menu off, Fire TV
            // Settings events go on below like any other app, so FireFrame's screen steps aside as before.
            if (String.valueOf(e.getClassName()).contains("HudActivity")) openHud();
            return;
        }
        takeover.inFront(p, String.valueOf(e.getClassName()));
    }

    // Back on the Amazon home screen brings FireFrame back (see Takeover.backPressed), as the logcat watcher does on
    // Fire OS 6. Once per press, on the key's release. The filter sees each key before the app in front does, so
    // Takeover still knows what was in front when Back was pressed: Back out of Fire TV settings onto HomeActivity
    // doesn't Cover. Not while the Overlay is up: Back there is for FireFrame's own screen (the Quick menu closing
    // hands the remote to Amazon's menu). Every key goes on to the app in front, Back included.
    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()
                && !hudOpen && !takeover.overlayShowing()) {
            takeover.backPressed();
        }
        return false;
    }

    // The quick menu: FireFrame's own version goes over Amazon's, which is closed again when this one is.
    void openHud() {
        if (FireFrameApp.crashGuardOn(this)) return; // after repeated crashes, Amazon's menu is left alone
        if (SystemClock.elapsedRealtime() < hudClosedUntil) return; // it is being closed: its window changing isn't a new menu
        if (overlay == null || hudOpen || !takeover.showForQuickMenu()) return;
        hudOpen = true;
        overlay.hud.openHud();
    }

    // The quick menu is done: QuickMenu.HUD_CLOSED if it was just closed, else the choice. Amazon's menu underneath is closed too,
    // and the choice is carried out once that is out of the way.
    void closeHud(final int which) {
        if (!hudOpen) return;
        hudOpen = false;
        hudClosedUntil = SystemClock.elapsedRealtime() + 2000;
        // The overlay stays up showing FireFrame's home, but gives up the remote so Back reaches Amazon's menu.
        takeover.unfocus();
        // Amazon only lets its own apps open the profile picker, so that one is chosen by pressing
        // the profile tile on Amazon's menu, which is still there underneath.
        if (which == QuickMenu.HUD_PROFILE && pressAmazonHud("text_profiles_label")) {
            takeover.hideAfter(700);
            return;
        }
        closeAmazonHud(which, 0, false);
    }

    // Sends Back to Amazon's menu once it has the remote (right after setFocusable(false) it may not yet),
    // then hides the overlay only when that menu is gone, or after about 1.5 s so the overlay never sticks.
    void closeAmazonHud(final int which, final int tries, final boolean backSent) {
        boolean sent = backSent;
        if (!sent && amazonMenuInFront()) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            sent = true;
        }
        if ((!sent || amazonMenuInFront()) && tries < 15) {
            final boolean again = sent;
            overlay.postDelayed(() -> closeAmazonHud(which, tries + 1, again), 100);
            return;
        }
        takeover.hide();
        if (which != QuickMenu.HUD_CLOSED) overlay.postDelayed(() -> runHudChoice(which), 350);
    }

    // Presses a tile of Amazon's quick menu: the one whose label has this view id.
    boolean pressAmazonHud(String labelId) {
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || !HUD_PACKAGE.contentEquals(root.getPackageName())) continue;
            for (AccessibilityNodeInfo label : root.findAccessibilityNodeInfosByViewId(HUD_PACKAGE + ":id/" + labelId)) {
                AccessibilityNodeInfo n = label;
                while (n != null && !n.isClickable()) n = n.getParent();
                if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
            }
        }
        return false;
    }

    boolean amazonMenuInFront() {
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (w.isFocused() && root != null && HUD_PACKAGE.contentEquals(root.getPackageName())) return true;
        }
        return false;
    }

    void runHudChoice(int which) {
        try {
            switch (which) {
                case QuickMenu.HUD_PROFILE: // only reached when Amazon's tile could not be pressed (see closeHud)
                    android.widget.Toast.makeText(this, L.t("Couldn't open that"), android.widget.Toast.LENGTH_SHORT).show();
                    break;
                case QuickMenu.HUD_APPS:
                    startActivity(new Intent(this, MainActivity.class).putExtra("open", "apps")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                    break;
                case QuickMenu.HUD_SLEEP:
                    if (android.os.Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
                    break;
                case QuickMenu.HUD_MIRROR:
                    startActivity(new Intent(Intent.ACTION_MAIN)
                            .setComponent(new ComponentName("com.amazon.cast.sink", "com.amazon.cast.sink.DisplayMirroringSinkActivity"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    break;
                case QuickMenu.HUD_SETTINGS:
                    takeover.pause(true); // Amazon's settings live in its launcher: don't cover them
                    startActivity(new Intent("amazon.intent.action.MAINSETTINGS").addCategory("android.intent.category.MAINSETTINGS")
                            .setComponent(new ComponentName(Takeover.AMAZON_HOME, "com.amazon.tv.launcher.ui.MainSettingsActivity"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    break;
                default:
                    break;
            }
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(this, L.t("Couldn't open that"), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    // Opens an app by pressing its tile on Amazon's launcher, behind the overlay. Amazon's launcher can
    // start apps right away; FireFrame can't for 5 seconds after Home. Amazon's window can take a
    // moment to show up, so this tries for about a second before falling back to a normal launch.
    void launchThroughAmazon(final String label, final Runnable otherwise, final int attempt) {
        if (pressAmazonTile(label)) return;
        if (takeover.overlayShowing() && attempt < 6) overlay.postDelayed(() -> launchThroughAmazon(label, otherwise, attempt + 1), 150);
        else otherwise.run();
    }

    boolean pressAmazonTile(String label) {
        if (!takeover.overlayShowing() || label == null) return false;
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || !Takeover.AMAZON_HOME.contentEquals(root.getPackageName())) continue;
            AccessibilityNodeInfo tile = find(root, label.toLowerCase());
            if (tile != null && tile.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        return false;
    }

    // A clickable node named like the app ("Hulu" matches "Hulu for Fire TV").
    static AccessibilityNodeInfo find(AccessibilityNodeInfo n, String label) {
        CharSequence d = n.getContentDescription();
        if (n.isClickable() && d != null && d.toString().toLowerCase().startsWith(label)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            AccessibilityNodeInfo hit = find(c, label);
            if (hit != null) return hit;
        }
        return null;
    }

    // "adb shell dumpsys activity service com.fireframe.home/.HomeService": test-device.sh reads the quick menu here,
    // since uiautomator can't see this overlay window. Android calls dump on the main thread, like the menu's own code.
    @Override
    protected void dump(java.io.FileDescriptor fd, java.io.PrintWriter pw, String[] args) {
        pw.print(overlay == null ? QuickMenu.DUMP_CLOSED : overlay.hud.dumpState());
    }

    @Override
    public void onInterrupt() {}
}
