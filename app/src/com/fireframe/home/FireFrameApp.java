package com.fireframe.home;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

// Runs before any screen. Tells the Crash guard about each crash, then lets Android's own handler do the rest.
// It is also where the rest of the app gets the Crash guard, on FireFrame's saved values and the wall clock.
public class FireFrameApp extends Application {
    private static Takeover takeover;

    // The process's one Home takeover, on FireFrame's Settings, the Crash guard and the uptime clock.
    // Main thread only, like Takeover itself.
    static Takeover takeover(Context c) {
        if (takeover == null) {
            final Context app = c.getApplicationContext();
            takeover = new Takeover(app.getPackageName(), SystemClock::elapsedRealtime, new Takeover.Device() {
                @Override public boolean amazonBlockOff() {
                    return "off".equals(PrefsStore.options(app).get(Options.AMAZON_BLOCK));
                }

                @Override public boolean crashGuardOn() {
                    return FireFrameApp.crashGuardOn(app);
                }

                @Override public void openAppScreen() {
                    app.startActivity(new Intent(app, MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                }

                @Override public void sayCrashGuard() {
                    Toast.makeText(app, L.t("FireFrame is paused after repeated crashes. Open it from the app list to turn it back on."),
                            Toast.LENGTH_LONG).show();
                }
            });
        }
        return takeover;
    }

    private static Dock dock;

    // The process's one Dock, on FireFrame's saved values: the App screen and the Overlay share it, so a change
    // made on one is there for the other. Main thread only, like Dock itself.
    static Dock dock(Context c) {
        if (dock == null) dock = new Dock(PrefsStore.of(c.getApplicationContext()));
        return dock;
    }

    private static Fetcher fetcher;

    // The process's one Fetcher, on the network, FireFrame's saved values and Settings, the wall clock, a new
    // thread per fetch and the main thread. The App screen and the Overlay share it, so a source is fetched once
    // for both. Main thread only, like Fetcher itself.
    static Fetcher fetcher(Context c) {
        if (fetcher == null) {
            Context app = c.getApplicationContext();
            String installed;
            try { installed = Updater.installed(app); } catch (Exception e) { installed = "0"; }
            Handler main = new Handler(Looper.getMainLooper());
            fetcher = new Fetcher(new NetHttp(), PrefsStore.of(app), PrefsStore.options(app), System::currentTimeMillis,
                    r -> new Thread(r).start(), main::post, new Daily.Files(app), Updater.latest(app), installed);
        }
        return fetcher;
    }

    private static Night night;

    // The process's one Night mode, on FireFrame's saved values and Settings and the TV's time zone. The App screen,
    // the Overlay and the accessibility service's veil over other apps share it, so the service hears of a moon
    // press or a night Setting change at once. Main thread only, like Night itself.
    static Night night(Context c) {
        if (night == null) {
            Context app = c.getApplicationContext();
            night = new Night(PrefsStore.of(app), PrefsStore.options(app), at -> {
                java.util.Calendar cal = java.util.Calendar.getInstance(); // the time zone as it is now
                cal.setTimeInMillis(at);
                return cal;
            });
        }
        return night;
    }

    static CrashGuard crashGuard(Context c) {
        return new CrashGuard(PrefsStore.of(c));
    }

    // Whether the Crash guard is on right now.
    static boolean crashGuardOn(Context c) {
        return crashGuard(c).active(System.currentTimeMillis());
    }

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, ex) -> {
            try {
                // The process is dying: sync, so the crash is written before it exits.
                new CrashGuard(PrefsStore.sync(this)).crashed(System.currentTimeMillis());
            } catch (Throwable ignored) {
                // Never throw from here: the crash itself must still get through.
            }
            if (previous != null) previous.uncaughtException(thread, ex);
        });
    }
}
