package com.fireframe.home;

import android.app.Application;
import android.content.Context;

// Runs before any screen. Tells the Crash guard about each crash, then lets Android's own handler do the rest.
// It is also where the rest of the app gets the Crash guard, on FireFrame's saved values and the wall clock.
public class FireFrameApp extends Application {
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
