package com.fireframe.home;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.fireframe.home.Tests.check;

// Checks for Options, through its interface, on an in-memory store.
final class OptionsTests {
    private OptionsTests() {}

    // Options on a store holding these saved values: key, value, key, value...
    static Options saved(String... keysAndValues) {
        MemoryStore s = new MemoryStore();
        for (int i = 0; i < keysAndValues.length; i += 2) s.put(keysAndValues[i], keysAndValues[i + 1]);
        return new Options(s);
    }

    // Whether r throws IllegalArgumentException, as Options does for unknown keys and bad values.
    static boolean rejects(Runnable r) {
        try { r.run(); return false; } catch (IllegalArgumentException e) { return true; }
    }

    static void run() {
        reads();
        cycles();
        sets();
        adb();
        effects();
        listing();
        readers();
    }

    static void reads() {
        check("get reads the stored value", saved("night", "manual").get(Options.NIGHT).equals("manual"));
        check("get reads the default when nothing is stored",
                saved().get(Options.NIGHT).equals("off") && saved().get(Options.NIGHT_FROM).equals("22"));
        MemoryStore s = new MemoryStore();
        s.put("night", "sometimes");
        check("a stored value that isn't allowed reads as the default", new Options(s).get(Options.NIGHT).equals("off"));
        check("and storage isn't rewritten", "sometimes".equals(s.get("night")));
        check("a typed-in Setting reads what is stored", saved("weather_city", "Berlin").get(Options.WEATHER_CITY).equals("Berlin"));
        check("a typed-in Setting defaults to nothing", saved().get(Options.WEATHER_CITY).isEmpty());
        check("get of an unknown key is rejected", rejects(() -> saved().get("night_ov")));
    }

    static void cycles() {
        Options o = saved();
        o.cycle(Options.NIGHT);
        check("cycle moves to the next value", o.get(Options.NIGHT).equals("manual"));
        o.cycle(Options.NIGHT);
        o.cycle(Options.NIGHT);
        check("cycle wraps around", o.get(Options.NIGHT).equals("off"));
        o = saved("night", "sometimes");
        o.cycle(Options.NIGHT);
        check("cycle from a value that isn't allowed moves on from the default", o.get(Options.NIGHT).equals("manual"));
        check("cycle reports the effect kinds", saved().cycle(Options.SLIDE).contains(Options.Effect.SLIDESHOW));
        check("cycle of a typed-in Setting is rejected", rejects(() -> saved().cycle(Options.WEATHER_CITY)));
        check("cycle of an unknown key is rejected", rejects(() -> saved().cycle("nope")));
    }

    static void sets() {
        MemoryStore s = new MemoryStore();
        Options o = new Options(s);
        Set<Options.Effect> e = o.set(Options.DOCK_SIZE, "compact");
        check("set stores the value", "compact".equals(s.get("dock_size")) && o.get(Options.DOCK_SIZE).equals("compact"));
        check("set reports the effect kinds", e.contains(Options.Effect.DOCK));
        check("set of a bad value is rejected and stores nothing",
                rejects(() -> o.set(Options.DOCK_SIZE, "huge")) && "compact".equals(s.get("dock_size")));
        check("set of an unknown key is rejected", rejects(() -> o.set("night_ov", "on")) && s.get("night_ov") == null);
        o.set(Options.WEATHER_CITY, "Vienna, Austria");
        check("set of a typed-in Setting stores any text", o.get(Options.WEATHER_CITY).equals("Vienna, Austria"));
    }

    static void adb() {
        Options o = saved();
        o.apply("night=manual,dock_size=compact");
        check("key=value,key=value applies every valid pair",
                o.get(Options.NIGHT).equals("manual") && o.get(Options.DOCK_SIZE).equals("compact"));

        MemoryStore s = new MemoryStore();
        o = new Options(s);
        Set<Options.Effect> e = o.apply("nope=1,night=sometimes,weather_city=Berlin,welcome=done,=,labels,lang=de");
        check("unknown keys, bad values, typed-in Settings and broken pairs are ignored, the rest applied",
                s.map.size() == 1 && o.get(Options.LANG).equals("de"));
        check("apply reports the effect kinds of what it applied", e.contains(Options.Effect.DOCK) && !e.contains(Options.Effect.NIGHT));
        check("nothing valid applies nothing", saved().apply("nope=1").isEmpty() && saved().apply("").isEmpty());

        o = saved();
        Set<Options.Effect> alias = o.applySlide("15");
        check("slide N behaves like slide=N", o.get(Options.SLIDE).equals("15") && alias.equals(saved().apply("slide=15")));
        s = new MemoryStore();
        o = new Options(s);
        check("slide with a value that isn't allowed is ignored", o.applySlide("7").isEmpty() && s.map.isEmpty());
        check("slide can't smuggle in other pairs", o.applySlide("5,lang=de").isEmpty() && s.map.isEmpty());
    }

    static void effects() {
        for (String k : new String[] {"lang", "labels", "dock_size", "dock_fit", "dock_style", "icons"}) check(k + " affects the Dock", effects(k).contains(Options.Effect.DOCK));
        int nights = 0;
        for (Options.Option opt : Options.all()) {
            if (!opt.key.startsWith("night")) continue;
            nights++;
            check(opt.key + " affects Night mode", opt.effects.contains(Options.Effect.NIGHT));
        }
        check("there are five night Settings", nights == 5);
        check("weather and temp affect the weather",
                effects("weather").contains(Options.Effect.WEATHER) && effects("temp").contains(Options.Effect.WEATHER));
        check("bg_source affects the wallpaper", effects("bg_source").contains(Options.Effect.WALLPAPER));
        check("slide affects the slideshow", effects("slide").contains(Options.Effect.SLIDESHOW));
        check("clock_size affects the clock", effects("clock_size").contains(Options.Effect.CLOCK));
        check("lang changes the language", effects("lang").contains(Options.Effect.LANGUAGE));
        check("glass and the screen are redrawn after every change, as today", Options.all().stream()
                .allMatch(opt -> opt.effects.containsAll(EnumSet.of(Options.Effect.GLASS, Options.Effect.SCREEN))));
        check("a Setting with no special effect has only those",
                effects("recent").equals(EnumSet.of(Options.Effect.GLASS, Options.Effect.SCREEN)));
        check("down_apps only changes what Down does, nothing is redrawn for it",
                effects("down_apps").equals(EnumSet.of(Options.Effect.GLASS, Options.Effect.SCREEN)));
    }

    static Set<Options.Effect> effects(String key) { return Options.find(key).effects; }

    // The Setting's default, then its values and labels in order: value, label, value, label.
    static boolean values(String key, String def, String... valuesAndLabels) {
        Options.Option o = Options.find(key);
        List<String> v = new ArrayList<>(), l = new ArrayList<>();
        for (int i = 0; i < valuesAndLabels.length; i += 2) {
            v.add(valuesAndLabels[i]);
            l.add(valuesAndLabels[i + 1]);
        }
        return o != null && o.def.equals(def) && o.values.equals(v) && o.labels.equals(l);
    }

    static void listing() {
        check("every Setting is listed once",
                Options.all().stream().map(o -> o.key).distinct().count() == Options.all().size() && Options.all().size() == 26);
        check("internal state is not a Setting", Arrays.asList("night_ov", "slide_at", "weather_at", "weather_lat", "weather_lon",
                "welcome", "dock", "hidden_apps", "wallpaper").stream().noneMatch(k -> Options.find(k) != null));
        check("find of an unknown key is null", Options.find("nope") == null);
        for (Options.Option opt : Options.all()) {
            if (opt.typedIn()) continue;
            check(opt.key + " has a label for every value", opt.labels.size() == opt.values.size());
            check(opt.key + "'s default is one of its values", opt.values.contains(opt.def));
        }
        Options.Option labels = Options.find(Options.LABELS);
        check("a Setting lists its values and labels in order", labels.values.equals(Arrays.asList("always", "focus", "never"))
                && labels.labels.equals(Arrays.asList("Always", "Only when selected", "Never")));
        // Upstream's keys and values (FireFrame 1.3.0), so the adb set list and later syncs match.
        check("Dock style is glass or tiles, glass by default", values(Options.DOCK_STYLE, "glass", "glass", "Glass bar", "tiles", "Separate tiles"));
        check("App icons is white or color, white by default", values(Options.ICONS, "white", "white", "White", "color", "In colour"));
        check("Down opens all apps is off or on, off by default", values(Options.DOWN_APPS, "off", "off", "Off", "on", "On"));
        check("the three keep upstream's keys", Options.DOCK_STYLE.equals("dock_style") && Options.ICONS.equals("icons")
                && Options.DOWN_APPS.equals("down_apps"));
        check("label gives the label of a value", labels.label("focus").equals("Only when selected"));
        check("label of a value that isn't allowed is the default's", labels.label("rubbish").equals("Always"));
        check("a Setting has its title", labels.title.equals("Labels") && Options.find(Options.QUICK_MENU).title.equals("Quick menu (Beta)"));
        Options.Option city = Options.find(Options.WEATHER_CITY);
        check("the weather city is typed in, with no value list", city.typedIn() && city.values.isEmpty());
        check("a typed-in Setting's label is the text itself", city.label("Berlin").equals("Berlin"));
        check("the wallpaper source keeps My photos", Options.find(Options.BG_SOURCE).values.contains("photos"));
    }

    // Every read of a Setting goes through Options: no other source file spells out a Setting's key (or a
    // default next to it) in a storage call, where a typo would compile and quietly read the default.
    static void readers() {
        Pattern call = Pattern.compile("\\.(?:getString|getBoolean|getInt|getLong|getFloat|putString|remove)\\(\"([a-z_]+)\"");
        File[] sources = new File("app/src/com/fireframe/home").listFiles((d, n) -> n.endsWith(".java") && !n.equals("Options.java"));
        check("the app's sources are found", sources != null && sources.length > 10);
        for (File f : sources) {
            String text;
            try { text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
            catch (IOException e) { throw new RuntimeException(e); }
            Matcher m = call.matcher(text);
            while (m.find()) check(f.getName() + " reads the Setting " + m.group(1) + " through Options", Options.find(m.group(1)) == null);
        }
    }
}
