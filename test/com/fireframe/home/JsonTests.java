package com.fireframe.home;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.fireframe.home.Tests.check;

// Checks for Json, the small reader the fetch parsers use.
final class JsonTests {
    private JsonTests() {}

    // The parsed value, or the text "malformed" when the reader refuses it.
    static Object read(String text) {
        try { return Json.parse(text).value(); } catch (Json.Malformed e) { return "malformed"; }
    }

    static boolean malformed(String text) { return "malformed".equals(read(text)); }

    static void run() {
        check("an empty object", read("{}") instanceof Map && ((Map<?, ?>) read("{}")).isEmpty());
        check("an object keeps its fields", String.valueOf(read("{\"a\":\"x\",\"b\":true}")).equals("{a=x, b=true}"));
        check("an array", Arrays.asList("a", 1.0, null).equals(read("[\"a\", 1, null]")));
        check("an empty array", ((List<?>) read(" [ ] ")).isEmpty());
        check("nesting", String.valueOf(read("{\"a\":[{\"b\":[1,{\"c\":{}}]}]}")).equals("{a=[{b=[1.0, {c={}}]}]}"));
        check("whitespace around everything", String.valueOf(read(" \n{ \"a\" :\t[ 1 , 2 ] }\r\n")).equals("{a=[1.0, 2.0]}"));

        check("simple escapes", "\" \\ / \b \f \n \r \t".equals(read("\"\\\" \\\\ \\/ \\b \\f \\n \\r \\t\"")));
        check("a \\u escape", "é·€".equals(read("\"\\u00e9\\u00B7\\u20ac\"")));
        check("a \\u surrogate pair", "\uD83C\uDF04".equals(read("\"\\ud83c\\udf04\"")));
        check("text that isn't escaped stays as it is", "Grüße · ok".equals(read("\"Grüße · ok\"")));

        check("an integer", Double.valueOf(42).equals(read("42")));
        check("a decimal", Double.valueOf(12.5).equals(read("12.5")));
        check("a negative number", Double.valueOf(-3.25).equals(read("-3.25")));
        check("an exponent", Double.valueOf(1500).equals(read("1.5e3")) && Double.valueOf(0.015).equals(read("1.5E-2")));
        check("zero", Double.valueOf(0).equals(read("0")) && Double.valueOf(-0.5).equals(read("-0.5")));

        check("true", Boolean.TRUE.equals(read("true")));
        check("false", Boolean.FALSE.equals(read("false")));
        check("null", read("null") == null);

        for (String bad : new String[] {"", "{", "}", "[1,]", "{\"a\":}", "{\"a\" 1}", "{a:1}", "\"open", "tru", "nul",
                "01", "1.", "-", ".5", "1e", "+1", "[1 2]", "{\"a\":1,}", "\"\\x\"", "\"\\u12g4\"", "{} {}", "[1]]", "<html>"}) {
            check("malformed input throws: " + bad, malformed(bad));
        }
        check("a raw line break in a string throws", malformed("\"a\nb\""));
        check("null input throws", malformed(null));

        // Reading fields
        try {
            Json j = Json.parse("{\"n\":3,\"s\":\"x\",\"o\":{\"t\":true},\"l\":[1,2],\"z\":null}");
            check("a number field", j.number("n") == 3 && j.integer("n") == 3);
            check("a text field", "x".equals(j.string("s")));
            check("a nested field", j.get("o").has("t") && !j.get("o").has("u"));
            check("a list field", j.list("l").size() == 2 && j.list("l").get(1).number() == 2);
            check("opt of a missing field is null", j.opt("nope") == null && j.opt("z") == null);
            check("optString falls back", "d".equals(j.optString("nope", "d")) && "x".equals(j.optString("s", "d"))
                    && "d".equals(j.optString("n", "d")));
        } catch (Json.Malformed e) {
            check("fields read without throwing: " + e.getMessage(), false);
        }
        check("a missing field throws", throwsMalformed(() -> Json.parse("{}").get("a")));
        check("a null field throws when required", throwsMalformed(() -> Json.parse("{\"a\":null}").string("a")));
        check("the wrong type throws", throwsMalformed(() -> Json.parse("{\"a\":\"1\"}").number("a"))
                && throwsMalformed(() -> Json.parse("[1]").get("a"))
                && throwsMalformed(() -> Json.parse("{\"a\":1}").list("a")));
    }

    interface Read { void run() throws Json.Malformed; }

    static boolean throwsMalformed(Read r) {
        try { r.run(); return false; } catch (Json.Malformed e) { return true; }
    }
}
