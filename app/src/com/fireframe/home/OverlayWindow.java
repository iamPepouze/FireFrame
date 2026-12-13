package com.fireframe.home;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.WindowManager;

// The Overlay's window, as Takeover sees it. The accessibility service (Fire OS 7/8) draws it as an accessibility
// overlay; the logcat watcher (Fire OS 6) as a system alert window, which needs the overlay permission.
final class OverlayWindow implements Takeover.Window {
    private static final int SHOWN = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_FULLSCREEN;
    private static final int HIDDEN = SHOWN | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;

    private final Context ctx;
    private final HomeScreen screen;
    private final WindowManager wm;
    private final WindowManager.LayoutParams lp;
    private final boolean needsPermission;
    private boolean added;

    static OverlayWindow accessibility(Context c, HomeScreen screen) {
        return new OverlayWindow(c, screen, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, false);
    }

    // Without the overlay permission it doesn't attach; a Cover still brings up the App screen, after Fire OS's 5 seconds.
    @SuppressWarnings("deprecation")
    static OverlayWindow systemAlert(Context c, HomeScreen screen) {
        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        return new OverlayWindow(c, screen, type, true);
    }

    private OverlayWindow(Context c, HomeScreen screen, int type, boolean needsPermission) {
        ctx = c;
        this.screen = screen;
        this.needsPermission = needsPermission;
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                type, HIDDEN, PixelFormat.OPAQUE);
        screen.setVisibility(View.GONE);
    }

    // Can fail if the service is being turned off and on at that moment; the next show tries again.
    @Override public boolean attach() {
        if (added) return true;
        if (needsPermission && Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(ctx)) return false;
        try {
            wm.addView(screen, lp);
            added = true;
        } catch (RuntimeException e) {
            added = false;
        }
        return added;
    }

    // The window is on the screen (shown or hidden): a window added after it goes above it.
    boolean attached() { return added; }

    // The service is stopping: off the screen.
    void detach() {
        if (added) wm.removeViewImmediate(screen);
        added = false;
    }

    @Override public void setShown(boolean shown) {
        screen.setVisibility(shown ? View.VISIBLE : View.GONE);
    }

    @Override public void onShown(boolean reset) {
        screen.onShown(reset);
    }

    @Override public void setFocusable(boolean focusable) {
        int flags = focusable ? SHOWN : HIDDEN;
        if (lp.flags == flags) return;
        lp.flags = flags;
        if (added) wm.updateViewLayout(screen, lp);
    }

    @Override public boolean menusOpen() {
        return !screen.layers.isEmpty();
    }

    @Override public void later(Runnable r, long delayMs) {
        screen.postDelayed(r, delayMs);
    }

    @Override public void cancel(Runnable r) {
        screen.removeCallbacks(r);
    }
}
