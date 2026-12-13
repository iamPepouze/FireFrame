package com.fireframe.home;

// The latest release on GitHub, as the Update check reads it: its version (the tag without a leading "v") and the
// address of its first .apk asset. Plain Java, so test.sh can check the parsing.
final class Release {
    final String version, apk;

    private Release(String version, String apk) {
        this.version = version;
        this.apk = apk;
    }

    // The release in GitHub's "latest release" answer. A release without an APK throws, like a malformed answer.
    static Release parse(String body) throws Json.Malformed {
        Json release = Json.parse(body);
        String version = release.string("tag_name").replaceFirst("^v", "");
        for (Json a : release.list("assets")) {
            if (a.string("name").endsWith(".apk")) return new Release(version, a.string("browser_download_url"));
        }
        throw new Json.Malformed("no APK in release " + version);
    }
}
