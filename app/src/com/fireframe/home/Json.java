package com.fireframe.home;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// A small JSON reader for the answers FireFrame fetches (weather, pictures of the day, releases). Plain Java, so
// test.sh can check it and the parsers built on it. A value reads as a Map (object), a List (array), a String,
// a Double (every number), a Boolean or null. Malformed input, and a field that is missing or of another type
// than asked for, throw Malformed.
final class Json {
    static final class Malformed extends Exception {
        Malformed(String why) { super(why); }
    }

    private final Object value;

    private Json(Object value) { this.value = value; }

    static Json parse(String text) throws Malformed {
        if (text == null) throw new Malformed("no text");
        Reader r = new Reader(text);
        Object v = r.value();
        r.space();
        if (r.at < text.length()) throw r.bad("text after the value");
        return new Json(v);
    }

    // The value as read: Map, List, String, Double, Boolean or null.
    Object value() { return value; }

    boolean has(String key) { return value instanceof Map && ((Map<?, ?>) value).containsKey(key); }

    // The field, which must be there and not null.
    Json get(String key) throws Malformed {
        Json j = opt(key);
        if (j == null) throw new Malformed("no " + key);
        return j;
    }

    // The field, or null when it is missing or null.
    Json opt(String key) throws Malformed {
        if (!(value instanceof Map)) throw new Malformed("not an object, looking for " + key);
        Object v = ((Map<?, ?>) value).get(key);
        return v == null ? null : new Json(v);
    }

    String string() throws Malformed {
        if (!(value instanceof String)) throw new Malformed("not a text: " + value);
        return (String) value;
    }

    double number() throws Malformed {
        if (!(value instanceof Double)) throw new Malformed("not a number: " + value);
        return (Double) value;
    }

    List<Json> list() throws Malformed {
        if (!(value instanceof List)) throw new Malformed("not a list: " + value);
        List<Json> l = new ArrayList<>();
        for (Object o : (List<?>) value) l.add(new Json(o));
        return l;
    }

    String string(String key) throws Malformed { return get(key).string(); }

    double number(String key) throws Malformed { return get(key).number(); }

    int integer(String key) throws Malformed { return (int) number(key); }

    List<Json> list(String key) throws Malformed { return get(key).list(); }

    // The text field, or def when it is missing or not a text.
    String optString(String key, String def) throws Malformed {
        Json j = opt(key);
        return j != null && j.value instanceof String ? (String) j.value : def;
    }

    private static final class Reader {
        final String s;
        int at;

        Reader(String s) { this.s = s; }

        Malformed bad(String why) { return new Malformed(why + " at " + at); }

        void space() {
            while (at < s.length() && " \t\n\r".indexOf(s.charAt(at)) >= 0) at++;
        }

        char peek() throws Malformed {
            if (at >= s.length()) throw bad("unexpected end");
            return s.charAt(at);
        }

        void expect(char c) throws Malformed {
            if (peek() != c) throw bad("expected " + c);
            at++;
        }

        Object value() throws Malformed {
            space();
            char c = peek();
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            if (s.startsWith("true", at)) { at += 4; return Boolean.TRUE; }
            if (s.startsWith("false", at)) { at += 5; return Boolean.FALSE; }
            if (s.startsWith("null", at)) { at += 4; return null; }
            throw bad("unexpected " + c);
        }

        Map<String, Object> object() throws Malformed {
            expect('{');
            Map<String, Object> m = new LinkedHashMap<>();
            space();
            if (peek() == '}') { at++; return m; }
            while (true) {
                space();
                String key = string();
                space();
                expect(':');
                m.put(key, value());
                space();
                if (peek() == ',') { at++; continue; }
                expect('}');
                return m;
            }
        }

        List<Object> array() throws Malformed {
            expect('[');
            List<Object> l = new ArrayList<>();
            space();
            if (peek() == ']') { at++; return Collections.unmodifiableList(l); }
            while (true) {
                l.add(value());
                space();
                if (peek() == ',') { at++; continue; }
                expect(']');
                return Collections.unmodifiableList(l);
            }
        }

        String string() throws Malformed {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = peek();
                at++;
                if (c == '"') return b.toString();
                if (c < 0x20) throw bad("a control character in a text");
                if (c != '\\') { b.append(c); continue; }
                char e = peek();
                at++;
                switch (e) {
                    case '"': case '\\': case '/': b.append(e); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case 'n': b.append('\n'); break;
                    case 'r': b.append('\r'); break;
                    case 't': b.append('\t'); break;
                    case 'u':
                        if (at + 4 > s.length()) throw bad("a short \\u escape");
                        int code = 0;
                        for (int i = 0; i < 4; i++) {
                            int d = Character.digit(s.charAt(at + i), 16);
                            if (d < 0) throw bad("a bad \\u escape");
                            code = code * 16 + d;
                        }
                        at += 4;
                        b.append((char) code);
                        break;
                    default: throw bad("a bad escape \\" + e);
                }
            }
        }

        Double number() throws Malformed {
            int start = at;
            if (peek() == '-') at++;
            if (peek() == '0') at++;
            else digits();
            if (at < s.length() && s.charAt(at) == '.') { at++; digits(); }
            if (at < s.length() && (s.charAt(at) == 'e' || s.charAt(at) == 'E')) {
                at++;
                if (peek() == '+' || peek() == '-') at++;
                digits();
            }
            return Double.valueOf(s.substring(start, at));
        }

        void digits() throws Malformed {
            char c = peek();
            if (c < '0' || c > '9') throw bad("expected a digit");
            while (at < s.length() && s.charAt(at) >= '0' && s.charAt(at) <= '9') at++;
        }
    }
}
