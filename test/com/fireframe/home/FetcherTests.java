package com.fireframe.home;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.fireframe.home.Tests.check;

// Checks for the Fetcher (when each source is fetched) and the parsers behind it, on canned answers.
final class FetcherTests {
    private FetcherTests() {}

    static final long MIN = Fetcher.MINUTE, HOUR = Fetcher.HOUR, NOW = 1_000 * HOUR;
    static final String RELEASES = "https://api.github.com/repos/o/r/releases/latest";
    static final String FORECAST = Weather.forecastUrl("52.5200", "13.4050");

    // Canned answers by address: a text body, a picture ("1920x1080", any number of bytes) or a failure (null).
    static final class FakeHttp implements Http {
        final Map<String, String> bodies = new HashMap<>();
        final Map<String, Long> sizes = new HashMap<>();
        final List<String> asked = new ArrayList<>();
        Runnable whileAsking; // runs once, during the next request: something changes while it is out

        FakeHttp answer(String url, String body) { bodies.put(url, body); return this; }

        // A picture of width x height, padded to bytes long.
        FakeHttp picture(String url, int width, int height, long bytes) {
            bodies.put(url, width + "x" + height);
            sizes.put(url, bytes);
            return this;
        }

        int count(String url) {
            int n = 0;
            for (String u : asked) if (u.equals(url)) n++;
            return n;
        }

        @Override public String read(String url) throws IOException {
            asked.add(url);
            if (whileAsking != null) { Runnable w = whileAsking; whileAsking = null; w.run(); }
            String b = bodies.get(url);
            if (b == null) throw new IOException("offline: " + url);
            return b;
        }

        @Override public InputStream open(String url) throws IOException {
            final byte[] head = read(url).getBytes(StandardCharsets.UTF_8);
            final long size = sizes.containsKey(url) ? sizes.get(url) : head.length;
            return new InputStream() { // the picture's size in its first bytes, then zeroes; never all in memory
                long at;

                @Override public int read() {
                    if (at >= size) return -1;
                    int b = at < head.length ? head[(int) at] : 0;
                    at++;
                    return b;
                }

                @Override public int read(byte[] b, int off, int len) {
                    if (at >= size) return -1;
                    int n = (int) Math.min(len, size - at);
                    for (int i = 0; i < n; i++) b[off + i] = at + i < head.length ? head[(int) (at + i)] : 0;
                    at += n;
                    return n;
                }
            };
        }
    }

    // Picture files in memory: save reads the "WxH" at the start of the stream.
    static final class FakePictures implements Fetcher.PictureFiles {
        final Set<String> kept = new HashSet<>();
        final Map<String, String> saved = new HashMap<>();
        int discarded;

        @Override public boolean has(String name) { return kept.contains(name); }

        @Override public int[] save(String name, InputStream in) throws IOException {
            ByteArrayOutputStream head = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            for (int n; (n = in.read(buf)) > 0; ) if (head.size() < 32) head.write(buf, 0, Math.min(n, 32));
            String text = head.toString("UTF-8").replace("\0", "");
            saved.put(name, text);
            String[] wh = text.split("x");
            return new int[] {Integer.parseInt(wh[0]), Integer.parseInt(wh[1])};
        }

        @Override public void keep(String name) throws IOException {
            if (saved.remove(name) == null) throw new IOException("nothing saved");
            kept.add(name);
        }

        @Override public void discard(String name) {
            saved.remove(name);
            discarded++;
        }
    }

    // A Fetcher on fakes. Background work waits in a queue until run(); the main runner runs at once.
    static final class Rig {
        final MemoryStore store = new MemoryStore();
        final Options options = new Options(store);
        final FakeHttp http = new FakeHttp();
        final FakePictures pictures = new FakePictures();
        final List<Runnable> queue = new ArrayList<>();
        final List<Fetcher.Source> told = new ArrayList<>();
        long now = NOW;
        final Fetcher fetcher = new Fetcher(http, store, options, () -> now, queue::add, Runnable::run, pictures, RELEASES, "1.2.0");

        Rig() {
            fetcher.listen(told::add);
            options.set(Options.UPDATE_CHECK, "off"); // each check turns on the sources it is about
        }

        // Weather on, for Berlin, with Open-Meteo answering.
        Rig weather() {
            options.set(Options.WEATHER, "on");
            store.put("weather_lat", "52.5200");
            store.put("weather_lon", "13.4050");
            http.answer(FORECAST, "{\"current\":{\"temperature_2m\":12.4,\"weather_code\":3}}");
            return this;
        }

        Rig update(String tag) {
            options.set(Options.UPDATE_CHECK, "daily");
            http.answer(RELEASES, "{\"tag_name\":\"" + tag + "\",\"assets\":[{\"name\":\"fireframe.apk\",\"browser_download_url\":\"https://x/f.apk\"}]}");
            return this;
        }

        // The Wikimedia picture of the day chosen, and today's answer a suitable picture.
        Rig wiki() {
            options.set(Options.BG_SOURCE, "wiki");
            http.answer(Pictures.wikimediaUrl(now), wikiAnswer(1280, "https://w/1280.jpg", "A lake")).picture("https://w/1280.jpg", 1920, 1080, 500_000);
            return this;
        }

        // The NASA picture of the day chosen; its answer is up to each check.
        Rig nasa() {
            options.set(Options.BG_SOURCE, "nasa");
            return this;
        }

        // Runs the queued background work, and what it queues in turn: count rounds.
        void run(int rounds) {
            for (int i = 0; i < rounds; i++) {
                List<Runnable> work = new ArrayList<>(queue);
                queue.clear();
                for (Runnable r : work) r.run();
            }
        }

        void run() { run(1); }

        int asked() { return http.asked.size(); }
    }

    static String wikiAnswer(int width, String source, String description) {
        return "{\"image\":{\"image\":{\"source\":\"" + source + "\",\"width\":" + width + ",\"height\":900},"
                + "\"thumbnail\":{\"source\":\"https://upload.wikimedia.org/t/a/b/N.jpg/640px-N.jpg\",\"width\":640},"
                + (description == null ? "" : "\"description\":{\"text\":\"" + description + "\",\"lang\":\"en\"},")
                + "\"title\":\"File:N.jpg\"}}";
    }

    static String nasaAnswer(String hdurl, String url, String type) {
        return "{\"title\":\"Moon\",\"media_type\":\"" + type + "\"" + (hdurl == null ? "" : ",\"hdurl\":\"" + hdurl + "\"")
                + ",\"url\":\"" + url + "\"}";
    }

    static void run() {
        L.lang = "en";
        timing();
        retries();
        fetchNow();
        updates();
        pictures();
        weatherParser();
        pictureParsers();
        releaseParser();
        weatherLine();
    }

    static void timing() {
        Rig r = new Rig().weather();
        r.fetcher.fetchDue();
        check("weather never fetched is due", r.queue.size() == 1);
        r.run();
        check("the reading is stored", "12.4".equals(r.store.get("weather_temp")) && "3".equals(r.store.get("weather_code"))
                && String.valueOf(NOW).equals(r.store.get("weather_at")));
        check("listeners are told of new weather", r.told.equals(Arrays.asList(Fetcher.Source.WEATHER)));
        r.now += 30 * MIN - 1;
        r.fetcher.fetchDue();
        check("weather isn't due within 30 minutes", r.queue.isEmpty());
        r.now += 1;
        r.fetcher.fetchDue();
        check("weather is due after 30 minutes", r.queue.size() == 1);
        r.fetcher.fetchDue();
        check("one fetch at a time", r.queue.size() == 1);

        r = new Rig().weather();
        r.store.put("weather_at", String.valueOf(NOW + 5 * HOUR));
        r.fetcher.fetchDue();
        check("a success time in the future is due", r.queue.size() == 1);

        r = new Rig().weather();
        r.store.put("weather_at", String.valueOf(NOW - MIN));
        r.fetcher.fetchDue();
        check("a recent success isn't due", r.queue.isEmpty());

        r = new Rig().weather();
        r.options.set(Options.WEATHER, "off");
        r.fetcher.fetchDue();
        check("weather off: nothing fetched", r.queue.isEmpty());
        r = new Rig().weather();
        r.store.remove("weather_lon");
        r.fetcher.fetchDue();
        check("weather without a city: nothing fetched", r.queue.isEmpty());
        r.fetcher.fetchNow(Fetcher.Source.WEATHER);
        check("nor fetched now", r.queue.isEmpty());

        r = new Rig().wiki();
        r.options.set(Options.BG_SOURCE, "builtin");
        r.fetcher.fetchDue();
        check("built-in wallpapers: no picture of the day fetched", r.queue.isEmpty());
        r.fetcher.fetchNow(Fetcher.Source.WIKI);
        check("nor fetched now", r.queue.isEmpty());
        r.options.set(Options.BG_SOURCE, "all");
        r.fetcher.fetchDue();
        check("all wallpapers: no picture of the day fetched", r.queue.isEmpty());

        r = new Rig();
        r.http.answer(RELEASES, "{}");
        r.fetcher.fetchDue();
        check("automatic update check off: nothing fetched", r.queue.isEmpty());

        r = new Rig().wiki();
        r.fetcher.fetchDue();
        r.run();
        r.now += 20 * HOUR - 1;
        r.fetcher.fetchDue();
        check("a picture isn't due within 20 hours", r.queue.isEmpty());
        r.pictures.kept.clear();
        r.fetcher.fetchDue();
        check("but is when its file is gone", r.queue.size() == 1);
        r = new Rig().wiki();
        r.store.put("daily_at_wiki", String.valueOf(NOW - 20 * HOUR));
        r.pictures.kept.add("wiki");
        r.fetcher.fetchDue();
        check("a picture is due after 20 hours", r.queue.size() == 1);

        r = new Rig().update("v1.2.0");
        r.store.put("update_checked", String.valueOf(NOW - 24 * HOUR + 1));
        r.fetcher.fetchDue();
        check("the update check isn't due within a day", r.queue.isEmpty());
        r.now += 1;
        r.fetcher.fetchDue();
        check("and is after a day", r.queue.size() == 1);
    }

    // A source failed at NOW: whether it is due at NOW + wait - 1 (it mustn't be) and at NOW + wait (it must).
    static void retryWait(String what, Rig r, Fetcher.Source s, long wait) {
        r.fetcher.fetchDue();
        r.run();
        check(what + " fails", r.store.get(s.successKey) == null && r.told.isEmpty());
        r.now = NOW + wait - 1;
        check(what + " waits after a failure", !r.fetcher.due(s));
        r.now = NOW + wait;
        check(what + " is tried again after its retry wait", r.fetcher.due(s));
    }

    static void retries() {
        Rig r = new Rig().weather();
        r.http.bodies.clear();
        retryWait("weather", r, Fetcher.Source.WEATHER, 5 * MIN);
        r = new Rig().wiki();
        r.http.bodies.clear();
        retryWait("Wikimedia", r, Fetcher.Source.WIKI, HOUR);
        r = new Rig().nasa();
        retryWait("NASA", r, Fetcher.Source.NASA, HOUR);
        r = new Rig().update("v1.3.0");
        r.http.bodies.clear();
        retryWait("the update check", r, Fetcher.Source.UPDATE, HOUR);
        check("a failed update check is retried after an hour, not a day", r.store.get("update_checked") == null);

        r = new Rig().nasa();
        r.fetcher.fetchDue();
        r.run();
        r.wiki();
        r.fetcher.fetchDue();
        check("a NASA failure doesn't delay Wikimedia", r.queue.size() == 1);

        r = new Rig().weather();
        r.http.bodies.clear();
        r.fetcher.fetchDue();
        r.run();
        r.weather();
        r.fetcher.fetchNow(Fetcher.Source.WEATHER);
        check("fetch now skips the retry wait", r.queue.size() == 1);
        r.run();
        r.now += MIN;
        check("and a success ends it", "12.4".equals(r.store.get("weather_temp")) && !r.fetcher.due(Fetcher.Source.WEATHER));
    }

    static void fetchNow() {
        Rig r = new Rig().weather();
        r.fetcher.fetchDue();
        r.run();
        r.fetcher.fetchNow(Fetcher.Source.WEATHER);
        check("fetch now skips the interval", r.queue.size() == 1);
        r.fetcher.fetchNow(Fetcher.Source.WEATHER);
        r.fetcher.fetchNow(Fetcher.Source.WEATHER);
        r.fetcher.fetchDue();
        check("fetch now while running doesn't start a second fetch beside it", r.queue.size() == 1);
        r.run(5);
        check("fetch now while running: exactly one more fetch", r.http.count(FORECAST) == 3);
        final Rig picked = new Rig().weather();
        r = picked;
        r.fetcher.fetchDue();
        r.http.whileAsking = () -> { // a new city is picked while the old one's weather is fetched
            picked.store.put("weather_lat", "48.1374");
            picked.fetcher.fetchNow(Fetcher.Source.WEATHER);
        };
        r.http.answer(Weather.forecastUrl("48.1374", "13.4050"), "{\"current\":{\"temperature_2m\":-1,\"weather_code\":0}}");
        r.run();
        check("a reading of the old city isn't stored for the new one", r.store.get("weather_at") == null && r.told.isEmpty());
        r.run();
        check("the new city's reading follows", "-1.0".equals(r.store.get("weather_temp")) && r.told.size() == 1);

        r = new Rig().wiki();
        r.fetcher.fetchNow(Fetcher.Source.WIKI);
        r.fetcher.fetchNow(Fetcher.Source.NASA);
        check("fetch now of a source that isn't chosen does nothing", r.queue.size() == 1);
    }

    static void updates() {
        Rig r = new Rig().update("v1.3.0");
        r.fetcher.fetchDue();
        r.run();
        check("the update check stores the version without its v", "1.3.0".equals(r.store.get("update_version")));
        check("and the APK", "https://x/f.apk".equals(r.store.get("update_url")));
        check("and when it was checked", String.valueOf(NOW).equals(r.store.get("update_checked")));
        check("listeners are told of an automatic check", r.told.equals(Arrays.asList(Fetcher.Source.UPDATE)));

        final List<String> answers = new ArrayList<>();
        r = new Rig();
        r.http.answer(RELEASES, "{\"tag_name\":\"v1.3.0\",\"assets\":[{\"name\":\"a.apk\",\"browser_download_url\":\"u\"}]}");
        r.fetcher.checkForUpdates((state, version) -> answers.add(state + " " + version));
        r.run();
        check("check for updates asks even with the automatic check off, and finds a newer version",
                answers.equals(Arrays.asList(Fetcher.AVAILABLE + " 1.3.0")));
        check("listeners aren't told of a check that was asked for", r.told.isEmpty());

        answers.clear();
        r = new Rig().update("v1.2.0");
        r.fetcher.checkForUpdates((state, version) -> answers.add(state + " " + version));
        r.run();
        check("the same version is up to date, answered with the installed one", answers.equals(Arrays.asList(Fetcher.UP_TO_DATE + " 1.2.0")));

        answers.clear();
        r = new Rig().update("v1.3.0");
        r.http.bodies.clear();
        r.fetcher.checkForUpdates((state, version) -> answers.add(state + " " + version));
        r.run();
        check("offline, check for updates fails", answers.equals(Arrays.asList(Fetcher.FAILED + " null")));

        answers.clear();
        r = new Rig().update("v1.3.0");
        r.fetcher.fetchDue();
        r.fetcher.checkForUpdates((state, version) -> answers.add(state + " " + version));
        r.run();
        check("check for updates during an automatic check waits for one more", answers.isEmpty() && r.queue.size() == 1);
        r.run();
        check("and is answered by it", answers.equals(Arrays.asList(Fetcher.AVAILABLE + " 1.3.0")) && r.http.count(RELEASES) == 2);
    }

    static void pictures() {
        Rig r = new Rig().nasa();
        r.http.answer(Pictures.NASA, nasaAnswer("https://n/hd.jpg", "https://n/sd.jpg", "image"))
                .picture("https://n/hd.jpg", 4000, 3000, Fetcher.MAX_PICTURE_BYTES + 1)
                .picture("https://n/sd.jpg", 1920, 1080, Fetcher.MAX_PICTURE_BYTES);
        r.fetcher.fetchDue();
        r.run();
        check("over 12 MB: the next address is used", r.pictures.kept.contains("nasa") && r.pictures.discarded == 1
                && r.http.count("https://n/sd.jpg") == 1);
        check("success stores the time and the credit", String.valueOf(NOW).equals(r.store.get("daily_at_nasa"))
                && "Moon  ·  NASA APOD".equals(r.store.get("daily_credit_nasa")));
        check("and tells listeners", r.told.equals(Arrays.asList(Fetcher.Source.NASA)));

        r = new Rig().nasa();
        r.http.answer(Pictures.NASA, nasaAnswer("https://n/hd.jpg", "https://n/sd.jpg", "image")).picture("https://n/sd.jpg", 1920, 1080, 1000);
        r.fetcher.fetchDue();
        r.run();
        check("the first address fails: the second is used", r.pictures.kept.contains("nasa") && r.http.count("https://n/hd.jpg") == 1);

        r = new Rig().nasa();
        r.http.answer(Pictures.NASA, nasaAnswer(null, "https://n/logo.png", "image")).picture("https://n/logo.png", 400, 400, 1000);
        r.fetcher.fetchDue();
        r.run();
        check("an unsuitable size is discarded", !r.pictures.has("nasa") && r.pictures.discarded == 1 && r.pictures.saved.isEmpty());
        check("and is a failure", r.store.get("daily_at_nasa") == null && r.told.isEmpty() && !r.fetcher.due(Fetcher.Source.NASA));

        r = new Rig().nasa();
        r.http.answer(Pictures.NASA, nasaAnswer("https://n/bad.jpg", "https://n/sd.jpg", "image")).answer("https://n/bad.jpg", "garbage")
                .picture("https://n/sd.jpg", 1920, 1080, 1000);
        r.fetcher.fetchDue();
        r.run();
        check("a picture that can't be read is discarded and the next address used",
                r.pictures.kept.contains("nasa") && r.pictures.discarded == 1 && r.pictures.saved.isEmpty());

        r = new Rig().nasa();
        r.http.answer(Pictures.NASA, nasaAnswer(null, "https://n/v", "video"));
        r.fetcher.fetchDue();
        r.run();
        check("a video entry fails without downloading", r.asked() == 1 && r.store.get("daily_at_nasa") == null);

        r = new Rig().wiki();
        r.fetcher.fetchDue();
        r.run();
        check("Wikimedia: the picture is kept with its credit", r.pictures.has("wiki")
                && "A lake  ·  Wikimedia Commons".equals(r.store.get("daily_credit_wiki")));
    }

    // What a parser gives, as text, or "fails" when it throws Json.Malformed.
    interface Parse { Object run() throws Json.Malformed; }

    static String parsed(Parse p) {
        try {
            Object o = p.run();
            return o instanceof String[] ? Arrays.toString((String[]) o) : String.valueOf(o);
        } catch (Json.Malformed e) {
            return "fails";
        } catch (RuntimeException e) {
            return "crashes: " + e;
        }
    }

    static void weatherParser() {
        check("weather: temperature and code", parsed(() -> {
            Weather.Reading r = Weather.reading("{\"latitude\":52.52,\"current\":{\"time\":\"2026-12-13T10:00\",\"temperature_2m\":-3.5,\"weather_code\":71}}");
            return r.temp + " " + r.code;
        }).equals("-3.5 71"));
        check("weather: a missing field fails", parsed(() -> Weather.reading("{\"current\":{\"temperature_2m\":1}}")).equals("fails"));
        check("weather: no current reading fails", parsed(() -> Weather.reading("{}")).equals("fails"));
        check("weather: not JSON fails", parsed(() -> Weather.reading("<html>")).equals("fails"));
        check("the forecast address", FORECAST.equals("https://api.open-meteo.com/v1/forecast?current=temperature_2m,weather_code&latitude=52.5200&longitude=13.4050"));

        check("geocoding: name and coordinates to 4 decimals", parsed(() -> Weather.place(
                "{\"results\":[{\"name\":\"Berlin\",\"latitude\":52.52437,\"longitude\":13.41053},{\"name\":\"Other\",\"latitude\":1,\"longitude\":2}]}"))
                .equals("[Berlin, 52.5244, 13.4105]"));
        check("geocoding: no results is none", parsed(() -> Weather.place("{\"generationtime_ms\":0.5}")).equals("null"));
        check("geocoding: empty results is none", parsed(() -> Weather.place("{\"results\":[]}")).equals("null"));
        check("geocoding: a result without coordinates fails", parsed(() -> Weather.place("{\"results\":[{\"name\":\"X\"}]}")).equals("fails"));
        check("the geocoding address, in German", Weather.lookupUrl("Köln am Rhein", true)
                .equals("https://geocoding-api.open-meteo.com/v1/search?count=1&format=json&language=de&name=K%C3%B6ln+am+Rhein"));
        check("and in English", Weather.lookupUrl("Paris", false).contains("&language=en&name=Paris"));
    }

    static String picture(Parse p) {
        return parsed(() -> {
            Pictures.Picture pic = (Pictures.Picture) p.run();
            return pic.urls + " " + pic.credit;
        });
    }

    static void pictureParsers() {
        check("Wikimedia: widened to 1920 when the original is at least that wide",
                picture(() -> Pictures.wikimedia(wikiAnswer(1920, "https://o.jpg", "Lake"))).equals(
                        "[https://upload.wikimedia.org/t/a/b/N.jpg/1920px-N.jpg] Lake  ·  Wikimedia Commons"));
        check("Wikimedia: the original source when it is narrower",
                picture(() -> Pictures.wikimedia(wikiAnswer(1919, "https://o.jpg", "Lake"))).startsWith("[https://o.jpg] "));
        String eighty = "0123456789012345678901234567890123456789012345678901234567890123456789012345678x";
        check("Wikimedia: a credit of 80 characters is kept whole",
                picture(() -> Pictures.wikimedia(wikiAnswer(1000, "o", eighty))).equals("[o] " + eighty + "  ·  Wikimedia Commons"));
        check("Wikimedia: a longer credit is cut to 80 characters",
                picture(() -> Pictures.wikimedia(wikiAnswer(1000, "o", eighty + "yz"))).equals("[o] " + eighty + "…  ·  Wikimedia Commons"));
        check("Wikimedia: no description, just the source",
                picture(() -> Pictures.wikimedia(wikiAnswer(1000, "o", null))).equals("[o] Wikimedia Commons"));
        check("Wikimedia: no image fails", picture(() -> Pictures.wikimedia("{\"tfa\":{}}")).equals("fails"));
        check("Wikimedia: no width fails", picture(() -> Pictures.wikimedia("{\"image\":{\"image\":{\"source\":\"o\"}}}")).equals("fails"));
        check("the Wikimedia address is the UTC day",
                Pictures.wikimediaUrl(1765670400000L - 1).endsWith("/featured/2025/12/13")
                        && Pictures.wikimediaUrl(1765670400000L).endsWith("/featured/2025/12/14"));

        check("NASA: hdurl, then url", picture(() -> Pictures.nasa(nasaAnswer("h", "u", "image"))).equals("[h, u] Moon  ·  NASA APOD"));
        check("NASA: url alone", picture(() -> Pictures.nasa(nasaAnswer(null, "u", "image"))).equals("[u] Moon  ·  NASA APOD"));
        check("NASA: no title is credited to NASA",
                picture(() -> Pictures.nasa("{\"media_type\":\"image\",\"url\":\"u\"}")).equals("[u] NASA  ·  NASA APOD"));
        check("NASA: a video fails", picture(() -> Pictures.nasa(nasaAnswer(null, "u", "video"))).equals("fails"));
        check("NASA: no media type fails", picture(() -> Pictures.nasa("{\"url\":\"u\"}")).equals("fails"));
        check("NASA: no url fails", picture(() -> Pictures.nasa("{\"media_type\":\"image\"}")).equals("fails"));
    }

    static void releaseParser() {
        Parse first = () -> {
            Release r = Release.parse("{\"tag_name\":\"v1.3.0.1\",\"assets\":[{\"name\":\"notes.txt\",\"browser_download_url\":\"t\"},"
                    + "{\"name\":\"fireframe-1.3.0.1.apk\",\"browser_download_url\":\"a1\"},{\"name\":\"b.apk\",\"browser_download_url\":\"a2\"}]}");
            return r.version + " " + r.apk;
        };
        check("GitHub: the v is dropped and the first .apk asset taken", parsed(first).equals("1.3.0.1 a1"));
        check("GitHub: a tag without v stays", parsed(() -> Release.parse(
                "{\"tag_name\":\"1.3.0\",\"assets\":[{\"name\":\"a.apk\",\"browser_download_url\":\"a\"}]}").version).equals("1.3.0"));
        check("GitHub: no APK fails", parsed(() -> Release.parse(
                "{\"tag_name\":\"v1\",\"assets\":[{\"name\":\"a.zip\",\"browser_download_url\":\"a\"}]}")).equals("fails"));
        check("GitHub: no assets fails", parsed(() -> Release.parse("{\"tag_name\":\"v1\"}")).equals("fails"));
        check("GitHub: no tag fails", parsed(() -> Release.parse("{\"message\":\"Not Found\"}")).equals("fails"));
    }

    static void weatherLine() {
        MemoryStore s = new MemoryStore();
        Options o = new Options(s);
        o.set(Options.WEATHER, "on");
        o.set(Options.TEMP, "c");
        s.put("weather_temp", "12.4");
        s.put("weather_code", "3");
        s.put("weather_at", String.valueOf(NOW - HOUR));
        check("a reading is shown", "Cloudy  12°C".equals(Weather.line(s, o, NOW)));
        s.put("weather_at", String.valueOf(NOW + MIN));
        check("a reading time in the future isn't shown", Weather.line(s, o, NOW).isEmpty());
        s.put("weather_at", String.valueOf(NOW - 3 * HOUR - 1));
        check("a reading older than 3 hours isn't shown", Weather.line(s, o, NOW).isEmpty());
        s.put("weather_at", String.valueOf(NOW));
        s.put("weather_temp", "12.0"); // stored as a float by an older version
        o.set(Options.TEMP, "f");
        check("in Fahrenheit", "Cloudy  54°F".equals(Weather.line(s, o, NOW)));
        s.remove("weather_at");
        check("no reading isn't shown", Weather.line(s, o, NOW).isEmpty());
        s.put("weather_at", String.valueOf(NOW));
        o.set(Options.WEATHER, "off");
        check("weather off isn't shown", Weather.line(s, o, NOW).isEmpty());
    }
}
