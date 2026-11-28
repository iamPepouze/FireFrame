package com.fireframe.home;

import java.util.HashMap;

// The Store for tests: a plain map.
final class MemoryStore implements Store {
    final HashMap<String, String> map = new HashMap<>();

    @Override public String get(String key) { return map.get(key); }
    @Override public void put(String key, String value) { map.put(key, value); }
    @Override public void remove(String key) { map.remove(key); }
}
