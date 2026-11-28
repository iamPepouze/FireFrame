package com.fireframe.home;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewTreeObserver;

// FireFrame as an app: the Home screen in a window of its own. See HomeScreen for everything else.
public class MainActivity extends Activity {
    HomeScreen screen;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // While the Crash guard is on only the app list opens FireFrame; anything else (Home, boot) leaves
        // Amazon's home screen alone. The app list's launch counts as the user wanting it back.
        if (!FireFrameApp.crashGuard(this).mayOpen(
                getIntent().hasCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), System.currentTimeMillis())) {
            finish();
            return;
        }
        screen = new HomeScreen(this, new HomeScreen.Host() {
            @Override public boolean isAppScreen() { return true; }
            @Override public void quickMenuClosed(int which) {}
            @Override public void menusClosed() {} // the Overlay's menus hold it up, not the App screen's
            @Override public boolean launchThroughAmazon(String label, Runnable otherwise) { return false; }
            @Override public void finish() { MainActivity.this.finish(); }
            @Override public void setNightVeil(float alpha) {} // the Overlay's copy drives it: this one sits under it
        });
        screen.applyExtras(getIntent());
        setContentView(screen);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        screen.applyExtras(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (screen == null) return; // finished in onCreate by the crash guard, see there
        final Takeover takeover = FireFrameApp.takeover(this);
        takeover.appScreenResumed();
        HomeWatcher.start(this);
        screen.onShown(false);
        screen.post(screen.welcome::startIfFresh);
        // Once this has drawn, the overlay covering Amazon's launcher can step aside. Not sooner, or
        // Amazon's launcher shows through for a moment.
        screen.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                screen.getViewTreeObserver().removeOnPreDrawListener(this);
                screen.postDelayed(takeover::appScreenDrawn, 150);
                return true;
            }
        });
    }

    // Fire TV starts on Amazon's home screen; this opens FireFrame once the TV has booted (Boot start), or FireFrame
    // has updated. Fire OS can say it has booted a minute after the TV is usable: by then the user may be in an
    // app, and Boot start leaves it alone (Takeover.mayBootStart).
    public static class Boot extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            final Context app = c.getApplicationContext();
            HomeWatcher.start(app);
            // A new version likely fixes whatever crashed, so an update ends the Crash guard.
            boolean updated = Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction());
            if (updated) FireFrameApp.crashGuard(app).updated();
            final Takeover takeover = FireFrameApp.takeover(app);
            if (updated || !HomeWatcher.wanted(app)) {
                bootStart(app, takeover, updated);
                return;
            }
            // Fire OS 6: the watcher only follows the event log from when it starts, so it hasn't seen what is in
            // front yet. Read the log's backlog off the main thread, then ask on it.
            final PendingResult result = goAsync();
            final Handler main = new Handler(Looper.getMainLooper());
            new Thread(() -> {
                Runnable seen = HomeWatcher.backlog(takeover);
                main.post(() -> {
                    if (seen != null) seen.run();
                    bootStart(app, takeover, false);
                    result.finish();
                });
            }, "FireFrame boot").start();
        }

        // On the main thread, like Takeover.
        static void bootStart(Context app, Takeover takeover, boolean updated) {
            if (!takeover.mayBootStart(updated)) return;
            app.startActivity(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }
}
