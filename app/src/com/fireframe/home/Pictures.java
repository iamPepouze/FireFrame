package com.fireframe.home;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

// Rules for the pictures of the day, and where they come from: Wikimedia Commons' featured picture of the UTC day,
// or NASA's Astronomy Picture of the Day. Plain Java, so test.sh can check them.
final class Pictures {
    private Pictures() {}

    static final String NASA = "https://api.nasa.gov/planetary/apod?api_key=DEMO_KEY";

    // A picture of the day: the addresses to try, in order, and the caption crediting it.
    static final class Picture {
        final List<String> urls;
        final String credit;

        Picture(List<String> urls, String credit) {
            this.urls = Collections.unmodifiableList(urls);
            this.credit = credit;
        }
    }

    // Wide and big enough for a 1080p screen: at least 1280 pixels across, and clearly wider than tall.
    // A logo, a thumbnail or a portrait picture would look wrong as a wallpaper.
    static boolean suitable(int width, int height) {
        return width >= 1280 && height >= 540 && width * 10 >= height * 12;
    }

    // The copy of a Wikimedia Commons thumbnail address in another width: ".../640px-Name.jpg" -> ".../1920px-Name.jpg".
    static String widen(String thumbnail, int width) {
        return thumbnail.replaceFirst("/\\d+px-([^/]+)$", "/" + width + "px-$1");
    }

    // Wikimedia's featured content for the UTC day of the time now.
    static String wikimediaUrl(long now) {
        SimpleDateFormat day = new SimpleDateFormat("yyyy/MM/dd", Locale.US);
        day.setTimeZone(TimeZone.getTimeZone("UTC"));
        return "https://api.wikimedia.org/feed/v1/wikipedia/en/featured/" + day.format(new Date(now));
    }

    // The featured image in Wikimedia's answer: 1920 pixels wide when the original is at least that wide, else the
    // original. Credited with its description, cut to 80 characters.
    static Picture wikimedia(String body) throws Json.Malformed {
        Json image = Json.parse(body).get("image");
        Json original = image.get("image");
        String url = original.number("width") >= 1920 ? widen(image.get("thumbnail").string("source"), 1920) : original.string("source");
        Json description = image.opt("description");
        String text = description == null ? "" : description.optString("text", "");
        String credit = (text.length() > 80 ? text.substring(0, 80) + "…" : text) + (text.isEmpty() ? "" : "  ·  ") + "Wikimedia Commons";
        return new Picture(Collections.singletonList(url), credit);
    }

    // NASA's entry for today: the big picture first, the plain one if that's missing or too big. An entry that isn't
    // a picture (a video, some days) throws.
    static Picture nasa(String body) throws Json.Malformed {
        Json apod = Json.parse(body);
        if (!"image".equals(apod.optString("media_type", null))) throw new Json.Malformed("today's entry is not a picture");
        Json hd = apod.opt("hdurl");
        List<String> urls = hd != null ? Arrays.asList(hd.string(), apod.string("url")) : Collections.singletonList(apod.string("url"));
        return new Picture(urls, apod.optString("title", "NASA") + "  ·  NASA APOD");
    }
}
