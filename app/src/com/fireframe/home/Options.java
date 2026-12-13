package com.fireframe.home;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Every user Setting, defined once: its key, its default, the values it allows with their English labels
// (translated where they are shown), and what a change of it affects. Reads and writes go through a Store.
// A stored value that isn't allowed reads as the default; storage isn't rewritten. What FireFrame keeps for
// itself (night_on, night_ov, slide_at, weather_at, weather_lat, weather_lon, welcome, update bookkeeping, the Dock's
// keys) is not a Setting and stays with the code that owns it.
final class Options {
    // What a change of a Setting affects, for the home screen to act on once per kind.
    enum Effect {
        LANGUAGE,  // the language of FireFrame's texts
        DOCK,      // how the Dock is drawn: tile size, width, style, icons, labels, Folder names
        NIGHT,     // Night mode: the veil and the moon button are redrawn, the veil over other apps too
        NIGHT_SCHEDULE, // when Night mode is on: the Moon override ends
        WEATHER,   // the Weather line: fetched again now
        WALLPAPER, // the wallpaper source
        SLIDESHOW, // the slideshow timer starts again
        CLOCK,     // the clock's size
        GLASS,     // the glass tint: redrawn after every change
        SCREEN,    // the time, date line, veil and wallpaper, as the minute tick redraws them: after every change
    }

    static final String LANG = "lang", CLOCK = "clock", CLOCK_SIZE = "clock_size", DATE = "date";
    static final String WEATHER = "weather", WEATHER_CITY = "weather_city", TEMP = "temp";
    static final String BG_SOURCE = "bg_source", SLIDE = "slide";
    static final String NIGHT = "night", NIGHT_STRENGTH = "night_strength", NIGHT_ALL = "night_all",
            NIGHT_FROM = "night_from", NIGHT_UNTIL = "night_until";
    static final String DOCK_SIZE = "dock_size", DOCK_FIT = "dock_fit", DOCK_STYLE = "dock_style", ICONS = "icons",
            DOWN_APPS = "down_apps", LABELS = "labels",
            DRAWER_LABELS = "drawer_labels", GLASS = "glass", RECENT = "recent";
    static final String UPDATE_CHECK = "update_check", AMAZON_BLOCK = "amazon_block", QUICK_MENU = "hud"; // the Quick menu

    // One Setting. values are what is stored, labels what is shown, in the same order. A typed-in Setting
    // (the weather city) has no values.
    static final class Option {
        final String key, title, def;
        final List<String> values, labels;
        final Set<Effect> effects;

        private Option(String key, String title, String def, String[] valuesAndLabels, Effect... effects) {
            List<String> v = new ArrayList<>(), l = new ArrayList<>();
            for (int i = 0; i < valuesAndLabels.length; i += 2) {
                v.add(valuesAndLabels[i]);
                l.add(valuesAndLabels[i + 1]);
            }
            this.key = key;
            this.title = title;
            this.def = def;
            this.values = Collections.unmodifiableList(v);
            this.labels = Collections.unmodifiableList(l);
            EnumSet<Effect> e = EnumSet.of(Effect.GLASS, Effect.SCREEN);
            e.addAll(Arrays.asList(effects));
            this.effects = Collections.unmodifiableSet(e);
        }

        boolean typedIn() { return values.isEmpty(); }

        boolean allows(String value) { return value != null && (typedIn() || values.contains(value)); }

        // The English label of a value; a value that isn't allowed has the default's. A typed-in value is its own label.
        String label(String value) {
            if (typedIn()) return value;
            int i = values.indexOf(value);
            return labels.get(i >= 0 ? i : values.indexOf(def));
        }
    }

    private static String[] choices(String... valuesAndLabels) { return valuesAndLabels; }

    private static final String[] OFF_ON = choices("off", "Off", "on", "On"), ON_OFF = choices("on", "On", "off", "Off");

    private static final Map<String, Option> ALL = new LinkedHashMap<>();

    private static void add(String key, String title, String def, String[] valuesAndLabels, Effect... effects) {
        ALL.put(key, new Option(key, title, def, valuesAndLabels, effects));
    }

    static {
        add(LANG, "Language", "auto", choices("auto", "Auto", "en", "English", "de", "Deutsch"), Effect.LANGUAGE, Effect.DOCK);
        add(CLOCK, "Clock", "auto", choices("auto", "Auto", "12", "12-hour", "24", "24-hour"));
        add(CLOCK_SIZE, "Clock size", "normal", choices("small", "Small", "normal", "Normal", "large", "Large"), Effect.CLOCK);
        add(DATE, "Date", "off", OFF_ON);
        add(WEATHER, "Weather", "off", OFF_ON, Effect.WEATHER);
        add(WEATHER_CITY, "Weather city", "", choices(), Effect.WEATHER);
        add(TEMP, "Temperature", "auto", choices("auto", "Auto", "c", "°C", "f", "°F"), Effect.WEATHER);
        add(BG_SOURCE, "Wallpaper source", "all", choices("all", "All", "builtin", "Built-in", "photos", "My photos",
                "wiki", "Wikimedia daily", "nasa", "NASA daily"), Effect.WALLPAPER);
        add(SLIDE, "Slideshow", "0", choices("0", "Off", "1", "1 min", "5", "5 min", "15", "15 min", "60", "1 hour"), // minutes
                Effect.SLIDESHOW);
        add(NIGHT, "Night mode", "off", choices("off", "Off", "manual", "Manual", "schedule", "Schedule"), Effect.NIGHT, Effect.NIGHT_SCHEDULE);
        add(NIGHT_STRENGTH, "Night strength", "medium", choices("light", "Light", "medium", "Medium", "strong", "Strong"), Effect.NIGHT);
        add(NIGHT_ALL, "Also in other apps (Beta)", "off", OFF_ON, Effect.NIGHT);
        add(NIGHT_FROM, "Night from", "22", choices("20", "20:00", "21", "21:00", "22", "22:00", "23", "23:00"), Effect.NIGHT, Effect.NIGHT_SCHEDULE);
        add(NIGHT_UNTIL, "Night until", "6", choices("5", "5:00", "6", "6:00", "7", "7:00", "8", "8:00"), Effect.NIGHT, Effect.NIGHT_SCHEDULE);
        add(DOCK_SIZE, "Dock size", "normal", choices("normal", "Normal", "compact", "Compact"), Effect.DOCK);
        add(DOCK_FIT, "Dynamic dock", "off", OFF_ON, Effect.DOCK);
        add(DOCK_STYLE, "Dock style", "glass", choices("glass", "Glass bar", "tiles", "Separate tiles"), Effect.DOCK);
        add(ICONS, "App icons", "white", choices("white", "White", "color", "In colour"), Effect.DOCK);
        add(DOWN_APPS, "Down opens all apps", "off", OFF_ON); // read on each Down press: nothing to redraw
        add(LABELS, "Labels", "always", choices("always", "Always", "focus", "Only when selected", "never", "Never"), Effect.DOCK);
        add(DRAWER_LABELS, "App names in the drawer", "on", ON_OFF);
        add(GLASS, "Glass", "normal", choices("light", "Light", "normal", "Normal", "dark", "Dark"));
        add(RECENT, "Recently used apps", "on", ON_OFF);
        add(UPDATE_CHECK, "Automatic update check", "daily", choices("daily", "On", "off", "Off"));
        add(AMAZON_BLOCK, "Block Amazon home screen", "on", ON_OFF);
        add(QUICK_MENU, "Quick menu (Beta)", "off", ON_OFF);
    }

    // Every Setting, in a fixed order.
    static List<Option> all() { return Collections.unmodifiableList(new ArrayList<>(ALL.values())); }

    // The Setting named key, or null if there is none.
    static Option find(String key) { return ALL.get(key); }

    private static Option option(String key) {
        Option o = ALL.get(key);
        if (o == null) throw new IllegalArgumentException("not a Setting: " + key);
        return o;
    }

    private final Store store;

    Options(Store store) { this.store = store; }

    // The stored value, or the default when nothing is stored or what is stored isn't allowed.
    String get(String key) {
        Option o = option(key);
        String v = store.get(key);
        return o.allows(v) ? v : o.def;
    }

    // Stores a value and returns what the change affects. A value the Setting doesn't allow is rejected.
    Set<Effect> set(String key, String value) {
        Option o = option(key);
        if (!o.allows(value)) throw new IllegalArgumentException(key + " doesn't allow " + value);
        store.put(key, value);
        return o.effects;
    }

    // Moves a list-valued Setting to its next value, wrapping around, and returns what the change affects.
    Set<Effect> cycle(String key) {
        Option o = option(key);
        if (o.typedIn()) throw new IllegalArgumentException(key + " is typed in");
        return set(key, o.values.get((o.values.indexOf(get(key)) + 1) % o.values.size()));
    }

    // The adb list ("night=manual,dock_size=compact", from --es set): applies every pair that names a list-valued
    // Setting and one of its values, and ignores the rest. Returns what the applied changes affect.
    Set<Effect> apply(String pairs) {
        EnumSet<Effect> e = EnumSet.noneOf(Effect.class);
        for (String kv : pairs.split(",")) {
            String[] p = kv.split("=", 2);
            if (p.length == 2) e.addAll(applyOne(p[0], p[1]));
        }
        return e;
    }

    // --es slide N: the same as --es set slide=N.
    Set<Effect> applySlide(String minutes) { return applyOne(SLIDE, minutes); }

    private Set<Effect> applyOne(String key, String value) {
        Option o = ALL.get(key);
        if (o == null || o.typedIn() || !o.allows(value)) return EnumSet.noneOf(Effect.class);
        return set(key, value);
    }
}
