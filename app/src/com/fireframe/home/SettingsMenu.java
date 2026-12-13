package com.fireframe.home;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

// What the Settings menu shows: its pages, in order, with their rows. A row is a Setting (by key, its title and
// values come from Options), a page of its own, or an action with no value to store. Titles are English,
// translated where they are shown. SettingsPages draws it and gives each action its handler.
final class SettingsMenu {
    private SettingsMenu() {}

    // A row that does something on OK instead of storing a value.
    enum Action {
        HIDDEN_APPS("Hidden apps"),             // opens the list of hidden apps
        CHECK_FOR_UPDATES("Check for updates"), // checks now; the row shows the result
        INSTALL_UPDATE("Install update"),       // shown only while a newer release is known
        SETUP_GUIDE("Setup guide");             // opens the Setup guide

        final String title;

        Action(String title) { this.title = title; }
    }

    // One row: exactly one of key, page and action is set.
    static final class Row {
        final String key;
        final Page page;
        final Action action;

        private Row(String key, Page page, Action action) {
            this.key = key;
            this.page = page;
            this.action = action;
        }

        String title() {
            return key != null ? Options.find(key).title : page != null ? page.title : action.title;
        }
    }

    static final class Page {
        final String title;
        final List<Row> rows;

        private Page(String title, Row... rows) {
            this.title = title;
            this.rows = Collections.unmodifiableList(Arrays.asList(rows));
        }
    }

    private static Row setting(String key) {
        if (Options.find(key) == null) throw new IllegalArgumentException("not a Setting: " + key);
        return new Row(key, null, null);
    }

    private static Row page(String title, Row... rows) { return new Row(null, new Page(title, rows), null); }

    private static Row action(Action a) { return new Row(null, null, a); }

    static final Page SETTINGS = new Page("Settings",
        setting(Options.LANG),
        setting(Options.CLOCK),
        setting(Options.CLOCK_SIZE),
        setting(Options.DATE),
        page("Weather",
            setting(Options.WEATHER),
            setting(Options.WEATHER_CITY),
            setting(Options.TEMP)),
        page("Background",
            setting(Options.BG_SOURCE),
            setting(Options.SLIDE)),
        page("Night mode",
            setting(Options.NIGHT),
            setting(Options.NIGHT_STRENGTH),
            setting(Options.NIGHT_ALL),
            setting(Options.NIGHT_FROM),
            setting(Options.NIGHT_UNTIL)),
        page("Dock and apps",
            setting(Options.DOCK_SIZE),
            setting(Options.DOCK_FIT),
            setting(Options.DOCK_STYLE),
            setting(Options.ICONS),
            setting(Options.DOWN_APPS),
            setting(Options.LABELS),
            setting(Options.DRAWER_LABELS),
            setting(Options.GLASS),
            setting(Options.RECENT),
            action(Action.HIDDEN_APPS)),
        setting(Options.AMAZON_BLOCK),
        page("Updates",
            action(Action.CHECK_FOR_UPDATES),
            setting(Options.UPDATE_CHECK),
            action(Action.INSTALL_UPDATE)),
        setting(Options.QUICK_MENU),
        action(Action.SETUP_GUIDE));
}
