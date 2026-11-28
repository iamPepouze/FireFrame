package com.fireframe.home;

// Checks for the parts of FireFrame that are plain Java. Run them with ./test.sh
public class Tests {
    static int failed;

    static void check(String what, boolean ok) {
        if (!ok) { failed++; System.out.println("FAIL  " + what); }
    }

    public static void main(String[] args) {
        // Version.newer
        check("1.10.0 is newer than 1.9.2", Version.newer("1.10.0", "1.9.2"));
        check("1.9.2 is not newer than 1.10.0", !Version.newer("1.9.2", "1.10.0"));
        check("1.1.4 is not newer than itself", !Version.newer("1.1.4", "1.1.4"));
        check("1.2 equals 1.2.0", !Version.newer("1.2", "1.2.0") && !Version.newer("1.2.0", "1.2"));
        check("2.0.0 is newer than 1.9.9", Version.newer("2.0.0", "1.9.9"));
        check("1.1.5 is newer than 1.1.4", Version.newer("1.1.5", "1.1.4"));
        check("1.2.0-beta counts as 1.2.0", !Version.newer("1.2.0-beta", "1.2.0"));
        check("rubbish is not newer", !Version.newer("abc", "1.0.0"));

        // Wmo
        check("code 0 is Clear", Wmo.describe(0).equals("Clear"));
        check("code 3 is Cloudy", Wmo.describe(3).equals("Cloudy"));
        check("code 63 is Rain", Wmo.describe(63).equals("Rain"));
        check("code 73 is Snow", Wmo.describe(73).equals("Snow"));
        check("code 81 is Showers", Wmo.describe(81).equals("Showers"));
        check("code 95 is Thunderstorm", Wmo.describe(95).equals("Thunderstorm"));
        check("unknown code is empty", Wmo.describe(-1).isEmpty() && Wmo.describe(1234).isEmpty());
        check("0 C is 32 F", Wmo.toFahrenheit(0) == 32);
        check("100 C is 212 F", Wmo.toFahrenheit(100) == 212);

        // Every weather name the app can show has a German text.
        for (int code = 0; code < 100; code++) {
            String name = Wmo.describe(code);
            check("German text for " + name, name.isEmpty() || L.DE.containsKey(name));
        }

        // L.t
        L.lang = "en";
        check("English stays English", L.t("Apps").equals("Apps") && L.t("Settings").equals("Settings"));
        L.lang = "de";
        check("German settings", L.t("Settings").equals("Einstellungen"));
        check("Unknown text stays as it is", L.t("No such text").equals("No such text"));
        check("Format strings keep %s", String.format(L.t("Weather: %s"), "Berlin").equals("Wetter: Berlin"));

        crashGuard();
        TakeoverTests.run();
        DockTests.run();

        // Pictures of the day
        check("1920x1080 is a wallpaper", Pictures.suitable(1920, 1080));
        check("a small logo is not", !Pictures.suitable(400, 400));
        check("a portrait picture is not", !Pictures.suitable(1500, 2000));
        check("a thumbnail is not", !Pictures.suitable(640, 360));
        check("widen swaps the width in a thumbnail address",
                Pictures.widen("https://upload.wikimedia.org/x/thumb/a/b/Name.jpg/640px-Name.jpg", 1920)
                        .equals("https://upload.wikimedia.org/x/thumb/a/b/Name.jpg/1920px-Name.jpg"));

        // CsvList (the hidden apps)
        check("a listed item is in the list", CsvList.has("a,b,c", "b"));
        check("part of an item is not in the list", !CsvList.has("a,b,c", "ab") && !CsvList.has("a,b,c", "a,b"));
        check("nothing is in the empty list", !CsvList.has("", "a") && !CsvList.has("a", ""));
        check("add to the empty list", CsvList.add("", "a").equals("a"));
        check("add to the end", CsvList.add("a,b", "c").equals("a,b,c"));
        check("add twice is once", CsvList.add("a,b", "a").equals("a,b"));
        check("add nothing changes nothing", CsvList.add("a", "").equals("a"));
        check("remove from the middle", CsvList.remove("a,b,c", "b").equals("a,c"));
        check("remove the only item", CsvList.remove("a", "a").isEmpty());
        check("remove what isn't there", CsvList.remove("a,b", "z").equals("a,b"));
        check("remove from the empty list", CsvList.remove("", "a").isEmpty());
        check("remove drops empty items", CsvList.remove("a,,b", "a").equals("b"));
        check("add then remove is empty", CsvList.remove(CsvList.add("", "x"), "x").isEmpty());

        // NightMath (the night schedule)
        check("23:00 is night from 22 to 6", NightMath.inWindow(23, 22, 6));
        check("0:00 and 3:00 are night from 22 to 6", NightMath.inWindow(0, 22, 6) && NightMath.inWindow(3, 22, 6));
        check("22:00 is the first night hour", NightMath.inWindow(22, 22, 6));
        check("6:00 is already day", !NightMath.inWindow(6, 22, 6));
        check("noon and 21:00 are day", !NightMath.inWindow(12, 22, 6) && !NightMath.inWindow(21, 22, 6));
        check("the other choices: 20 to 8", NightMath.inWindow(20, 20, 8) && NightMath.inWindow(7, 20, 8) && !NightMath.inWindow(8, 20, 8) && !NightMath.inWindow(19, 20, 8));
        check("a window inside one day", NightMath.inWindow(13, 12, 14) && !NightMath.inWindow(14, 12, 14) && !NightMath.inWindow(11, 12, 14));
        check("every hour is day or night, never both ends open",
                java.util.stream.IntStream.range(0, 24).filter(h -> NightMath.inWindow(h, 22, 6)).count() == 8);

        // ReleaseCheck (what a v* tag must agree with before CI makes a Release draft)
        check("a tag that differs from versionName fails, saying so",
                String.valueOf(ReleaseCheck.check("v1.2.0.3", "1.2.0.2", 10, null, null, 0)).contains("v1.2.0.3"));
        check("the next fork version with a higher versionCode passes",
                ReleaseCheck.check("v1.2.0.2", "1.2.0.2", 10, "v1.2.0.1", "1.2.0.1", 9) == null);
        check("the same versionName as the previous tag fails",
                ReleaseCheck.check("v1.2.0.1", "1.2.0.1", 10, "v1.2.0.1", "1.2.0.1", 9) != null);
        check("an older versionName than the previous tag fails",
                ReleaseCheck.check("v1.1.4", "1.1.4", 10, "v1.2.0.1", "1.2.0.1", 9) != null);
        check("a forgotten versionCode bump fails, saying which tag had it",
                "versionCode 9 is not higher than 9 at v1.2.0.1".equals(ReleaseCheck.check("v1.2.0.2", "1.2.0.2", 9, "v1.2.0.1", "1.2.0.1", 9)));
        check("a lower versionCode fails",
                ReleaseCheck.check("v1.2.0.2", "1.2.0.2", 8, "v1.2.0.1", "1.2.0.1", 9) != null);
        check("the first fork version after an upstream merge passes",
                ReleaseCheck.check("v1.3.0.1", "1.3.0.1", 12, "v1.2.0.9", "1.2.0.9", 11) == null);
        check("a fork counter past 9 passes",
                ReleaseCheck.check("v1.2.0.10", "1.2.0.10", 19, "v1.2.0.9", "1.2.0.9", 18) == null);
        check("with no previous tag only the tag must match",
                ReleaseCheck.check("v1.0.0", "1.0.0", 1, null, null, 0) == null);
        check("a tag without its v is read the same way",
                ReleaseCheck.check("1.2.0.2", "1.2.0.2", 10, "v1.2.0.1", "1.2.0.1", 9) == null);

        if (failed > 0) { System.out.println(failed + " failed"); System.exit(1); }
        System.out.println("All checks passed");
    }

    // A Crash guard on a fresh in-memory store that has crashed at each of the given times.
    static CrashGuard crashedAt(long... times) {
        CrashGuard g = new CrashGuard(new MemoryStore());
        for (long t : times) g.crashed(t);
        return g;
    }

    static void crashGuard() {
        long min = 60 * 1000, hour = 60 * min, now = 100 * min;

        // The rule: 3 crashes within 5 minutes turns the guard on
        check("3 crashes in 1 minute turn the guard on", crashedAt(now - 50_000, now - 30_000, now - 10_000).active(now));
        check("2 crashes don't", !crashedAt(now - 30_000, now - 10_000).active(now));
        check("3 crashes spread over 10 minutes don't", !crashedAt(now - 9 * min, now - 4 * min, now).active(now));
        check("crashes older than 5 minutes are ignored",
                !crashedAt(now - 20 * min, now - 10 * min, now - 6 * min, now - 1 * min).active(now));
        check("no crashes, no guard", !crashedAt().active(now));

        // Its length and saved state
        CrashGuard g = crashedAt(now - 2 * min, now - 1 * min, now);
        check("the guard is on until just before one hour", g.active(now + hour - 1));
        check("and off at one hour", !g.active(now + hour));

        MemoryStore s = new MemoryStore();
        g = new CrashGuard(s);
        for (int i = 1; i <= 7; i++) g.crashed(i * hour);
        check("only the last 5 crash times are kept, comma separated",
                (3 * hour + "," + 4 * hour + "," + 5 * hour + "," + 6 * hour + "," + 7 * hour).equals(s.get("crashes")));
        check("no guard after crashes an hour apart", s.get("safe_until") == null);

        s = new MemoryStore();
        g = new CrashGuard(s);
        g.crashed(now - 2000);
        g.crashed(now - 1000);
        g.crashed(now);
        check("crash times are saved as today", ((now - 2000) + "," + (now - 1000) + "," + now).equals(s.get("crashes")));
        check("the end time is saved as today", String.valueOf(now + hour).equals(s.get("safe_until")));

        // Ending it
        g = crashedAt(now - 2000, now - 1000, now);
        check("a launch from the app list opens", g.mayOpen(true, now + min));
        check("and ends the guard", !g.active(now + min));
        g = crashedAt(now - 2000, now - 1000, now);
        check("any other launch is refused", !g.mayOpen(false, now + min));
        check("and keeps the guard", g.active(now + min));
        check("with no guard, an app list launch opens", crashedAt().mayOpen(true, now));
        check("with no guard, any other launch opens", crashedAt().mayOpen(false, now));
        g = crashedAt(now - 2000, now - 1000, now);
        g.updated();
        check("an update ends the guard", !g.active(now + min));
        s = new MemoryStore();
        g = new CrashGuard(s);
        g.crashed(now - 2000);
        g.crashed(now - 1000);
        g.crashed(now);
        g.mayOpen(true, now);
        check("ending the guard forgets the crashes", s.get("crashes") == null && s.get("safe_until") == null);

        // Clock jumps
        s = new MemoryStore();
        s.put("safe_until", String.valueOf(now + 3 * 24 * hour));
        check("an end time 3 days ahead (clock went backwards) counts as expired", !new CrashGuard(s).active(now));
        s = new MemoryStore();
        s.put("crashes", (now + 10 * hour) + "," + (now + 11 * hour));
        g = new CrashGuard(s);
        g.crashed(now);
        check("future crash times don't count toward the rule", !g.active(now));
        check("and are dropped on the next write", String.valueOf(now).equals(s.get("crashes")));
        s = new MemoryStore();
        s.put("crashes", "rubbish,,x");
        g = new CrashGuard(s);
        g.crashed(now);
        check("a garbage crashes value is treated as empty", String.valueOf(now).equals(s.get("crashes")) && !g.active(now));
        s = new MemoryStore();
        s.put("safe_until", "rubbish");
        check("a garbage end time is off", !new CrashGuard(s).active(now));
    }
}
