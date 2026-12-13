package com.fireframe.home;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.fireframe.home.Tests.check;

// Checks that the Settings menu, the Setup guide and fireframe.sh's setup agree with Options.
final class SettingsMenuTests {
    private SettingsMenuTests() {}

    static void run() {
        menu();
        guide();
        shell();
    }

    // A page as "Title: row, row, [page], row": what the Settings menu shows, in order.
    static String shown(SettingsMenu.Page p) {
        List<String> rows = new ArrayList<>();
        for (SettingsMenu.Row r : p.rows) rows.add(r.page != null ? "[" + r.title() + "]" : r.title());
        return p.title + ": " + String.join(", ", rows);
    }

    static SettingsMenu.Page sub(SettingsMenu.Page p, String title) {
        for (SettingsMenu.Row r : p.rows) if (r.page != null && r.page.title.equals(title)) return r.page;
        return null;
    }

    static void menu() {
        SettingsMenu.Page top = SettingsMenu.SETTINGS;
        check("the Settings page shows the same rows in the same order", shown(top).equals("Settings: Language, Clock, Clock size, "
                + "Date, [Weather], [Background], [Night mode], [Dock and apps], Block Amazon home screen, [Updates], "
                + "Quick menu (Beta), Setup guide"));
        String[] pages = {
            "Weather: Weather, Weather city, Temperature",
            "Background: Wallpaper source, Slideshow",
            "Night mode: Night mode, Night strength, Also in other apps (Beta), Night from, Night until",
            "Dock and apps: Dock size, Dynamic dock, Dock style, App icons, Down opens all apps, Labels, App names in the drawer, Glass, Recently used apps, Hidden apps",
            "Updates: Check for updates, Automatic update check, Install update",
        };
        for (String want : pages) {
            SettingsMenu.Page p = sub(top, want.substring(0, want.indexOf(':')));
            check("the " + want.substring(0, want.indexOf(':')) + " page shows the same rows in the same order",
                    p != null && shown(p).equals(want));
        }

        List<SettingsMenu.Row> all = new ArrayList<>();
        collect(top, all);
        int settings = 0, actions = 0;
        for (SettingsMenu.Row r : all) {
            int kinds = (r.key != null ? 1 : 0) + (r.page != null ? 1 : 0) + (r.action != null ? 1 : 0);
            check("a row is a Setting, a page or an action: " + r.title(), kinds == 1);
            if (r.key != null) {
                settings++;
                check("a setting row names a real Setting: " + r.key, Options.find(r.key) != null);
            }
            if (r.action != null) actions++;
        }
        check("every Setting has one row in the Settings menu", settings == Options.all().size()
                && all.stream().filter(r -> r.key != null).map(r -> r.key).distinct().count() == Options.all().size());
        check("the four action rows are actions, not Settings", actions == 4 && Arrays.stream(SettingsMenu.Action.values())
                .allMatch(a -> all.stream().filter(r -> r.action == a).count() == 1));
        for (SettingsMenu.Row r : all) check("a row has its German text: " + r.title(), L.DE.containsKey(r.title()));
        SettingsMenu.Page dock = sub(top, "Dock and apps");
        for (String key : new String[] {Options.DOCK_STYLE, Options.ICONS, Options.DOWN_APPS}) {
            check("the Dock and apps page has a row for " + key, dock != null && dock.rows.stream().anyMatch(r -> key.equals(r.key)));
            Options.Option o = Options.find(key);
            check(key + "'s values have their German text", o != null && o.labels.stream().allMatch(L.DE::containsKey));
        }
        check("every page title has its German text", L.DE.containsKey(top.title)
                && all.stream().filter(r -> r.page != null).allMatch(r -> L.DE.containsKey(r.page.title)));
        check("no fake setting keys remain", Arrays.asList("hidden_apps_open", "update_now", "update_install", "welcome_open")
                .stream().noneMatch(k -> Options.find(k) != null || all.stream().anyMatch(r -> k.equals(r.key))));
    }

    static void collect(SettingsMenu.Page p, List<SettingsMenu.Row> into) {
        for (SettingsMenu.Row r : p.rows) {
            into.add(r);
            if (r.page != null) collect(r.page, into);
        }
    }

    static void guide() {
        int named = 0;
        for (SetupGuide.Step st : SetupGuide.STEPS) {
            check("a Setup guide step has a label for every value: " + st.title, st.labels.size() == st.values.size());
            if (st.key == null) continue;
            named++;
            Options.Option o = Options.find(st.key);
            check("a Setup guide step names a real Setting: " + st.key, o != null && !o.typedIn());
            if (o == null) continue;
            for (int i = 0; i < st.values.size(); i++) {
                String v = st.values.get(i);
                check("the " + st.key + " step offers only real values: " + v, o.values.contains(v));
                check("the " + st.key + " step shows the Setting's label for " + v, o.label(v).equals(st.labels.get(i)));
            }
        }
        check("eight Setup guide steps are Settings", named == 8);
        SetupGuide.Step bg = step(Options.BG_SOURCE);
        check("the Setup guide still leaves out My photos", bg != null && !bg.values.contains("photos") && bg.values.size() == 4);
        SetupGuide.Step labels = step(Options.LABELS);
        check("a step keeps its own title", labels != null && labels.title.equals("App names"));
        check("the Weather step stays custom", SetupGuide.STEPS.contains(SetupGuide.WEATHER) && SetupGuide.WEATHER.key == null
                && SetupGuide.WEATHER.title.equals("Weather")
                && SetupGuide.WEATHER.values.equals(Arrays.asList("off", "city", "next"))
                && SetupGuide.WEATHER.labels.equals(Arrays.asList("Off", "Choose a city…", "Next")));
        SetupGuide.Step welcome = SetupGuide.STEPS.get(0);
        check("the Setup guide opens on Welcome to FireFrame, offering Set up and Skip", welcome.key == null
                && welcome.title.equals("Welcome to FireFrame") && welcome.labels.equals(Arrays.asList("Set up", "Skip")));
        check("the Welcome screen has its German texts", L.DE.containsKey(welcome.title)
                && welcome.labels.stream().allMatch(L.DE::containsKey));
        check("the Setup guide has its 11 screens", SetupGuide.STEPS.size() == 11);
    }

    static SetupGuide.Step step(String key) {
        for (SetupGuide.Step st : SetupGuide.STEPS) if (key.equals(st.key)) return st;
        return null;
    }

    // pick <key> "<title>" "<text>" value=Label value="Label with spaces"...
    static final Pattern PICK = Pattern.compile("^\\s*pick\\s+(\\S+)\\s+\"[^\"]*\"\\s+\"[^\"]*\"\\s+(.*)$");
    static final Pattern CHOICE = Pattern.compile("([^\\s=]+)=(\"[^\"]*\"|\\S+)");

    static void shell() {
        List<String> lines;
        try {
            lines = Files.readAllLines(Paths.get("fireframe.sh"), StandardCharsets.UTF_8);
        } catch (IOException e) {
            check("fireframe.sh can be read", false);
            return;
        }
        int picks = 0;
        for (String line : lines) {
            Matcher m = PICK.matcher(line);
            if (!m.matches()) continue;
            picks++;
            Options.Option o = Options.find(m.group(1));
            check("fireframe.sh picks a real Setting: " + m.group(1), o != null && !o.typedIn());
            Matcher c = CHOICE.matcher(m.group(2));
            int choices = 0;
            while (c.find()) {
                choices++;
                check("fireframe.sh offers only real values for " + m.group(1) + ": " + c.group(1), o != null && o.allows(c.group(1)));
            }
            check("fireframe.sh's " + m.group(1) + " offers choices", choices > 0);
        }
        check("fireframe.sh has its 8 pick lines", picks == 8);
        check("fireframe.sh sets the slideshow with --es set slide=N",
                lines.stream().noneMatch(l -> l.contains("--es slide")) && lines.stream().anyMatch(l -> l.contains("--es set slide=")));
    }
}
