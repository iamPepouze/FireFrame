package com.fireframe.home;

// Where FireFrame's saved values live, as strings. The app uses SharedPreferences (PrefsStore); tests use a map.
interface Store {
    // The saved value, or null if there is none.
    String get(String key);

    void put(String key, String value);

    void remove(String key);
}
