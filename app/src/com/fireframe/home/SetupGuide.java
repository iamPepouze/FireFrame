package com.fireframe.home;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// The Setup guide's screens, in order. Most name a Setting and offer some of its values, with the labels Options
// gives them; each keeps its own title and text. The others (the first, Weather and the last) are custom: their
// choices aren't values of a Setting, and Welcome acts on them itself. Texts are English, translated where shown.
final class SetupGuide {
    private SetupGuide() {}

    // key null: a custom step. values are what is chosen, labels what is shown, in the same order.
    static final class Step {
        final String key, title, text;
        final List<String> values, labels;

        private Step(String key, String title, String text, List<String> values, List<String> labels) {
            this.key = key;
            this.title = title;
            this.text = text;
            this.values = Collections.unmodifiableList(values);
            this.labels = Collections.unmodifiableList(labels);
        }
    }

    // A step on a Setting, offering these of its values.
    private static Step setting(String key, String title, String text, String... values) {
        Options.Option o = Options.find(key);
        List<String> labels = new ArrayList<>();
        for (String v : values) labels.add(o == null ? v : o.label(v));
        return new Step(key, title, text, Arrays.asList(values), labels);
    }

    // A step whose choices aren't a Setting's values: value, label, value, label...
    private static Step custom(String title, String text, String... valuesAndLabels) {
        List<String> v = new ArrayList<>(), l = new ArrayList<>();
        for (int i = 0; i < valuesAndLabels.length; i += 2) {
            v.add(valuesAndLabels[i]);
            l.add(valuesAndLabels[i + 1]);
        }
        return new Step(null, title, text, v, l);
    }

    // Off turns the weather off, Choose a city opens the city box, Next keeps what is set.
    static final Step WEATHER = custom("Weather",
            "Shows the weather under the clock. It needs the internet: the coordinates of your city go to open-meteo.com, a free weather service, about every 30 minutes, which shows the TV's IP address to that service. Default: Off.",
            "off", "Off", "city", "Choose a city…", "next", "Next");

    static final List<Step> STEPS = Collections.unmodifiableList(Arrays.asList(
        custom("Welcome to FireFrame",
                "FireFrame replaces Amazon's home screen with a calm one. The next screens explain the main features and let you turn them on or leave them off. Every option, and more, is in Settings, top right. Nothing leaves the TV unless you turn on the weather or a picture of the day.",
                "go", "Set up", "skip", "Skip"),
        setting(Options.LANG, "Language",
                "The language of FireFrame's menus. Auto follows the TV. Default: Auto.",
                "auto", "en", "de"),
        setting(Options.CLOCK, "Clock",
                "12 or 24 hours. Auto follows the TV. Default: Auto.",
                "auto", "12", "24"),
        setting(Options.DATE, "Date",
                "Shows today's date under the clock. Default: Off.",
                "off", "on"),
        WEATHER,
        setting(Options.BG_SOURCE, "Background",
                "Where the wallpaper comes from. The built-in pictures work offline. Wikimedia or NASA picture of the day downloads one new picture a day (one request, up to 12 MB) and shows the TV's IP address to that site. Your own photos can be added from a computer later. Default: All.",
                "all", "builtin", "wiki", "nasa"),
        setting(Options.NIGHT, "Night mode",
                "A warm, dark veil over FireFrame for the evening, with a moon button in the top row. Manual: you turn it on with the moon. Schedule: on from 22:00 to 6:00, which you can change in Settings. It uses almost no resources. Default: Off.",
                "off", "manual", "schedule"),
        setting(Options.DOCK_SIZE, "Dock size",
                "Normal or compact app tiles. Compact shows more of the wallpaper. Default: Normal.",
                "normal", "compact"),
        setting(Options.LABELS, "App names",
                "Shows the name under each app: always, only under the selected app, or never. Default: Always.",
                "always", "focus", "never"),
        setting(Options.QUICK_MENU, "Quick menu (Beta)",
                "A long press on Home opens FireFrame's own quick menu (Profiles, Apps, Sleep, Mirror display, Settings) instead of Amazon's. It is new: Amazon's menu may show for a moment before it. With it off, Amazon's menu stays as it is. Default: Off.",
                "off", "on"),
        custom("Fewer Amazon ads and less tracking",
                "Only a computer can switch off Amazon's built-in apps, so FireFrame can't do it here. On a computer in the same network, run:\n\n./fireframe.sh setup %s\n\nIt explains each group, asks before it changes anything, and everything can be undone.",
                "done", "Finish")));
}
