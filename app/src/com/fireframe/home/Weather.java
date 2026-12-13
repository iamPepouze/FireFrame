package com.fireframe.home;

import java.net.URLEncoder;
import java.util.Locale;

// Current weather for the home screen, from Open-Meteo (open-meteo.com, free, no account or key).
// Off until the user turns it on and picks a city in FireFrame's settings. Then it sends the city's
// coordinates, and the TV's IP address as with any request, to Open-Meteo, about every 30 minutes
// (the Fetcher decides when). Plain Java, so test.sh can check the requests, the parsing and the line.
final class Weather {
    private Weather() {}

    static final long STALE = 3 * 60 * 60 * 1000L; // older than this isn't shown at all

    // A reading: the temperature in °C and the WMO weather code.
    static final class Reading {
        final double temp;
        final int code;

        Reading(double temp, int code) {
            this.temp = temp;
            this.code = code;
        }
    }

    static String forecastUrl(String lat, String lon) {
        return "https://api.open-meteo.com/v1/forecast?current=temperature_2m,weather_code&latitude=" + lat + "&longitude=" + lon;
    }

    // The current reading in Open-Meteo's forecast answer.
    static Reading reading(String body) throws Json.Malformed {
        Json cur = Json.parse(body).get("current");
        return new Reading(cur.number("temperature_2m"), cur.integer("weather_code"));
    }

    static String lookupUrl(String city, boolean german) {
        try {
            return "https://geocoding-api.open-meteo.com/v1/search?count=1&format=json&language="
                    + (german ? "de" : "en") + "&name=" + URLEncoder.encode(city, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e); // every Java has UTF-8
        }
    }

    // {name, latitude, longitude} of the best match in Open-Meteo's geocoding answer, the coordinates to
    // 4 decimals, or null if there is none.
    static String[] place(String body) throws Json.Malformed {
        Json found = Json.parse(body).opt("results");
        if (found == null || found.list().isEmpty()) return null;
        Json c = found.list().get(0);
        return new String[] {c.string("name"),
                String.format(Locale.US, "%.4f", c.number("latitude")),
                String.format(Locale.US, "%.4f", c.number("longitude"))};
    }

    // The best match for a city, as place gives it. Blocks on the network, so call it off the main thread.
    // Throws when offline.
    static String[] lookup(Http http, String city) throws Exception {
        return place(http.read(lookupUrl(city, L.german())));
    }

    // "Cloudy  12°C", or "" when weather is off, has no reading yet, or the reading is too old to trust or
    // dated in the future (the clock was wrong when it was stored).
    static String line(Store store, Options options, long now) {
        if (!"on".equals(options.get(Options.WEATHER))) return "";
        long at = Fetcher.time(store.get("weather_at"));
        if (at == 0 || at > now || now - at > STALE) return "";
        String unit = options.get(Options.TEMP);
        boolean f = "f".equals(unit) || ("auto".equals(unit) && "US".equals(Locale.getDefault().getCountry()));
        double c;
        int code;
        try {
            c = Double.parseDouble(store.get("weather_temp"));
            code = Integer.parseInt(store.get("weather_code"));
        } catch (RuntimeException e) {
            return ""; // half a reading: nothing to show
        }
        String temp = Math.round(f ? Wmo.toFahrenheit(c) : c) + (f ? "°F" : "°C");
        String name = L.t(Wmo.describe(code));
        return name.isEmpty() ? temp : name + "  " + temp;
    }
}
