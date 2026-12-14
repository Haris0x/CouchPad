package com.projectp.tvremote.data

/** Built-in shortcuts for popular Google TV apps. */
object AppCatalog {

    val all: List<Shortcut> = listOf(
        app("netflix", "Netflix", "https://www.netflix.com/title"),
        app("youtube", "YouTube", "https://www.youtube.com"),
        app("primevideo", "Prime Video", "https://app.primevideo.com"),
        app("disneyplus", "Disney+", "https://www.disneyplus.com"),
        app("youtubemusic", "YouTube Music", market("com.google.android.youtube.tvmusic")),
        app("spotify", "Spotify", market("com.spotify.tv.android")),
        app("plex", "Plex", market("com.plexapp.android")),
        app("appletv", "Apple TV", market("com.apple.atve.androidtv.appletv")),
        app("twitch", "Twitch", market("tv.twitch.android.app")),
        app("playstore", "Play Store", market("com.android.vending")),
    )

    val defaults: List<Shortcut> = all.take(4)

    private val packageName = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    /** "com.foo.bar" → "market://launch?id=com.foo.bar"; anything containing "://" unchanged; trims whitespace; null if blank/invalid. */
    fun linkFromUserInput(input: String): String? {
        val s = input.trim()
        return when {
            s.isEmpty() -> null
            "://" in s -> if (s.any { it.isWhitespace() }) null else s
            packageName.matches(s) -> market(s)
            else -> null
        }
    }

    private fun market(pkg: String) = "market://launch?id=$pkg"

    private fun app(id: String, label: String, link: String) = Shortcut(id = id, label = label, link = link, iconKey = id)
}
