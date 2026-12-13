package com.fireframe.home;

import android.content.Context;
import android.content.SharedPreferences;

// The Store on FireFrame's SharedPreferences. Values saved by older versions as another type (safe_until was
// a long) read as their text. Writes are applied in the background, or written at once with sync().
final class PrefsStore implements Store {
    private final SharedPreferences prefs;
    private final boolean sync;

    private PrefsStore(Context c, boolean sync) {
        this.prefs = Updater.prefs(c);
        this.sync = sync;
    }

    static PrefsStore of(Context c) {
        return new PrefsStore(c, false);
    }

    // The user's Settings, on this storage.
    static Options options(Context c) {
        return new Options(of(c));
    }

    // For the crash handler: each write reaches storage before it returns, as the process is about to exit.
    static PrefsStore sync(Context c) {
        return new PrefsStore(c, true);
    }

    @Override
    public String get(String key) {
        try {
            return prefs.getString(key, null);
        } catch (ClassCastException e) {
            return String.valueOf(prefs.getAll().get(key)); // saved as another type by an older version
        }
    }

    @Override
    public void put(String key, String value) {
        save(prefs.edit().putString(key, value));
    }

    @Override
    public void remove(String key) {
        save(prefs.edit().remove(key));
    }

    private void save(SharedPreferences.Editor e) {
        if (sync) e.commit(); else e.apply();
    }
}
