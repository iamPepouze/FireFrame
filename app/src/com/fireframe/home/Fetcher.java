package com.fireframe.home;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

// When the Weather line, the Picture of the day and the Update check are fetched, and the fetching itself. One per
// process (FireFrameApp.fetcher). Plain Java, so test.sh can check it: the network, the stored values, the
// Settings, the clock, the picture files and the two threads come in as ports.
//
// A source is due when its Setting allows it, it isn't being fetched already, its last success is older than its
// interval (or lies in the future: the clock was wrong when it was stored) and it hasn't failed within its retry
// wait. Fetch now skips the interval and the retry wait. The fetch runs on the background runner; its outcome is
// recorded, and listeners told, on the main runner. Call it from the main thread only.
final class Fetcher {
    static final long MINUTE = 60 * 1000L, HOUR = 60 * MINUTE;
    static final long MAX_PICTURE_BYTES = 12 * 1024 * 1024; // pictures bigger than this are skipped
    static final int UP_TO_DATE = 0, AVAILABLE = 1, FAILED = 2; // what an Update check found

    enum Source {
        WEATHER("weather_at", 30 * MINUTE, 5 * MINUTE),
        WIKI("daily_at_wiki", 20 * HOUR, HOUR), // a too-big picture would fail again and again: an hour between tries
        NASA("daily_at_nasa", 20 * HOUR, HOUR),
        UPDATE("update_checked", 24 * HOUR, HOUR);

        final String successKey; // where the time of the last success is stored
        final long interval, retry;

        Source(String successKey, long interval, long retry) {
            this.successKey = successKey;
            this.interval = interval;
            this.retry = retry;
        }

        // "wiki" or "nasa" for a picture of the day, as the wallpaper source and the files name it; else null.
        String picture() {
            return this == WIKI ? "wiki" : this == NASA ? "nasa" : null;
        }
    }

    interface Clock { long now(); } // the wall clock, in milliseconds

    interface Listener { void changed(Source source); } // a source has new data; on the main thread

    interface Answer { void done(int state, String version); } // a Check for updates; on the main thread

    // Where a picture of the day is kept, by its name ("wiki" or "nasa").
    interface PictureFiles {
        boolean has(String name); // a kept picture is there

        int[] save(String name, InputStream in) throws IOException; // to a temporary file; returns {width, height}

        void keep(String name) throws IOException; // the saved picture becomes the kept one

        void discard(String name); // the saved picture is thrown away
    }

    private final Http http;
    private final Store store;
    private final Options options;
    private final Clock clock;
    private final Executor background, main;
    private final PictureFiles pictures;
    private final String releasesUrl, installedVersion;

    private final Set<Source> running = EnumSet.noneOf(Source.class);
    private final Set<Source> again = EnumSet.noneOf(Source.class); // fetch now came while running: one more after it
    private final Map<Source, Long> failedAt = new EnumMap<>(Source.class);
    private final List<Listener> listeners = new ArrayList<>();
    private List<Answer> answers = new ArrayList<>(); // waiting for the next Update check to start

    // releasesUrl: GitHub's latest release of the repo to follow. installedVersion: the versionName running now.
    Fetcher(Http http, Store store, Options options, Clock clock, Executor background, Executor main, PictureFiles pictures,
            String releasesUrl, String installedVersion) {
        this.http = http;
        this.store = store;
        this.options = options;
        this.clock = clock;
        this.background = background;
        this.main = main;
        this.pictures = pictures;
        this.releasesUrl = releasesUrl;
        this.installedVersion = installedVersion;
    }

    void listen(Listener l) { listeners.add(l); }

    void unlisten(Listener l) { listeners.remove(l); }

    // Fetches every source that is due. From the minute tick, and when a home screen is shown.
    void fetchDue() {
        for (Source s : Source.values()) if (due(s)) start(s);
    }

    boolean due(Source s) {
        if (!allowed(s) || running.contains(s)) return false;
        long now = clock.now(), last = time(store.get(s.successKey));
        boolean old = now - last >= s.interval || last > now || (s.picture() != null && !pictures.has(s.picture()));
        Long failed = failedAt.get(s);
        boolean waiting = failed != null && now >= failed && now - failed < s.retry;
        return old && !waiting;
    }

    // Fetches the source now, whatever its interval and retry wait, if its Setting allows it. When it is being
    // fetched already, exactly one more fetch follows that one.
    void fetchNow(Source s) {
        if (!allowedNow(s)) return;
        if (running.contains(s)) again.add(s);
        else start(s);
    }

    // "Check for updates": asks GitHub now, whatever the Automatic update check Setting, and answers with what it
    // found. Listeners aren't told of an Update check that was asked for: the answer says it.
    void checkForUpdates(Answer a) {
        answers.add(a);
        fetchNow(Source.UPDATE);
    }

    private boolean allowed(Source s) {
        switch (s) {
            case WEATHER:
                return "on".equals(options.get(Options.WEATHER)) && store.get("weather_lat") != null && store.get("weather_lon") != null;
            case WIKI: case NASA:
                return s.picture().equals(options.get(Options.BG_SOURCE));
            default:
                return !"off".equals(options.get(Options.UPDATE_CHECK));
        }
    }

    private boolean allowedNow(Source s) {
        return s == Source.UPDATE || allowed(s);
    }

    private void start(final Source s) {
        running.add(s);
        final List<Answer> asked = s == Source.UPDATE ? answers : new ArrayList<Answer>();
        if (s == Source.UPDATE) answers = new ArrayList<>();
        background.execute(() -> {
            String found = null;
            boolean ok;
            try {
                found = fetch(s);
                ok = true;
            } catch (Exception e) {
                ok = false; // offline, the service is down, or its answer is of no use: tried again after the retry wait
            }
            final boolean success = ok;
            final String version = found;
            main.execute(() -> finished(s, success, version, asked));
        });
    }

    private void finished(Source s, boolean ok, String version, List<Answer> asked) {
        running.remove(s);
        if (ok) failedAt.remove(s);
        else failedAt.put(s, clock.now());
        if (ok && asked.isEmpty()) for (Listener l : new ArrayList<>(listeners)) l.changed(s);
        for (Answer a : asked) {
            if (!ok) a.done(FAILED, null);
            else if (Version.newer(version, installedVersion)) a.done(AVAILABLE, version);
            else a.done(UP_TO_DATE, installedVersion);
        }
        if (again.remove(s)) fetchNow(s);
    }

    // Fetches and stores one source, on the background runner. Throws when it fails. Returns the release's version
    // for an Update check.
    private String fetch(Source s) throws Exception {
        switch (s) {
            case WEATHER:
                String lat = store.get("weather_lat"), lon = store.get("weather_lon");
                Weather.Reading r = Weather.reading(http.read(Weather.forecastUrl(lat, lon)));
                // Another city was picked meanwhile: this reading is of the old one. Its fetch now follows this one.
                if (!lat.equals(store.get("weather_lat")) || !lon.equals(store.get("weather_lon"))) throw new IOException("the city changed");
                store.put("weather_temp", String.valueOf(r.temp));
                store.put("weather_code", String.valueOf(r.code));
                store.put(s.successKey, String.valueOf(clock.now()));
                return null;
            case WIKI: case NASA:
                fetchPicture(s);
                return null;
            default:
                Release release = Release.parse(http.read(releasesUrl));
                store.put("update_version", release.version);
                store.put("update_url", release.apk);
                store.put(s.successKey, String.valueOf(clock.now()));
                return release.version;
        }
    }

    private void fetchPicture(Source s) throws Exception {
        String name = s.picture();
        Pictures.Picture p = s == Source.WIKI ? Pictures.wikimedia(http.read(Pictures.wikimediaUrl(clock.now())))
                : Pictures.nasa(http.read(Pictures.NASA));
        for (String url : p.urls) {
            try {
                int[] size;
                try (InputStream in = new Capped(http.open(url), MAX_PICTURE_BYTES)) {
                    size = pictures.save(name, in);
                }
                // Only real wallpapers: a logo, a thumbnail or a portrait picture would look wrong full screen.
                if (!Pictures.suitable(size[0], size[1])) {
                    pictures.discard(name);
                    continue;
                }
                pictures.keep(name);
                store.put(s.successKey, String.valueOf(clock.now()));
                store.put("daily_credit_" + name, p.credit);
                return;
            } catch (Exception e) {
                pictures.discard(name); // offline, too big or unreadable: the next address, if there is one
            }
        }
        throw new IOException("no address gave a wallpaper picture");
    }

    // A stored time: a number, as written by this version or by an older one, else 0 (never).
    static long time(String stored) {
        if (stored == null) return 0;
        try { return Long.parseLong(stored.trim()); } catch (NumberFormatException e) { return 0; }
    }

    // A stream that throws once more than max bytes have come through it.
    private static final class Capped extends FilterInputStream {
        private long left;

        Capped(InputStream in, long max) {
            super(in);
            left = max;
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count(1);
            return b;
        }

        @Override
        public int read(byte[] buf, int off, int len) throws IOException {
            int n = super.read(buf, off, len);
            if (n > 0) count(n);
            return n;
        }

        private void count(long n) throws IOException {
            left -= n;
            if (left < 0) throw new IOException("picture too big");
        }
    }
}
