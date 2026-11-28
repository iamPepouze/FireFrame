package com.fireframe.home;

// What a v* tag must agree with before CI makes a Release draft. Plain Java, so test.sh can check it
// and the release workflow can run it with just a JDK. It compares versions with Version.newer, the
// same way the Update check does, so a Release CI lets through is one the TV offers.
final class ReleaseCheck {
    private ReleaseCheck() {}

    // For release-check.sh: <tag> <versionName> <versionCode> [<prevTag> <prevVersionName> <prevVersionCode>].
    // Prints what's wrong and exits 1, or prints nothing.
    public static void main(String[] a) {
        String why = a.length >= 6 ? check(a[0], a[1], Integer.parseInt(a[2]), a[3], a[4], Integer.parseInt(a[5]))
                : check(a[0], a[1], Integer.parseInt(a[2]), null, null, 0);
        if (why != null) { System.err.println(why); System.exit(1); }
    }

    // null when the tag may become a Release, else one line saying what's wrong.
    // prevTag, prevName and prevCode describe the previous v* tag; prevTag is null when there is none.
    static String check(String tag, String name, int code, String prevTag, String prevName, int prevCode) {
        String v = tag.replaceFirst("^v", "");
        if (!v.equals(name)) return "tag " + tag + " doesn't match versionName " + name;
        if (prevTag == null) return null;
        if (!Version.newer(name, prevName)) return "versionName " + name + " is not newer than " + prevName + " at " + prevTag;
        if (code <= prevCode) return "versionCode " + code + " is not higher than " + prevCode + " at " + prevTag;
        return null;
    }
}
