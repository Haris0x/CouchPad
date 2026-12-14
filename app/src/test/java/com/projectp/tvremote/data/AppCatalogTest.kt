package com.projectp.tvremote.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppCatalogTest {

    @Test
    fun catalogueContainsTenAppsInOrder() {
        assertEquals(
            listOf(
                "Netflix", "YouTube", "Prime Video", "Disney+", "YouTube Music",
                "Spotify", "Plex", "Apple TV", "Twitch", "Play Store",
            ),
            AppCatalog.all.map { it.label },
        )
    }

    @Test
    fun defaultsAreFirstFour() {
        assertEquals(AppCatalog.all.take(4), AppCatalog.defaults)
    }

    @Test
    fun idsUniqueAndIconKeyEqualsId() {
        assertEquals(AppCatalog.all.size, AppCatalog.all.map { it.id }.toSet().size)
        AppCatalog.all.forEach { assertEquals(it.id, it.iconKey) }
    }

    @Test
    fun knownLinks() {
        val byId = AppCatalog.all.associate { it.id to it.link }
        assertEquals("https://www.netflix.com/title", byId["netflix"])
        assertEquals("https://www.youtube.com", byId["youtube"])
        assertEquals("https://app.primevideo.com", byId["primevideo"])
        assertEquals("https://www.disneyplus.com", byId["disneyplus"])
        assertEquals("market://launch?id=com.google.android.youtube.tvmusic", byId["youtubemusic"])
        assertEquals("market://launch?id=com.spotify.tv.android", byId["spotify"])
        assertEquals("market://launch?id=com.plexapp.android", byId["plex"])
        assertEquals("market://launch?id=com.apple.atve.androidtv.appletv", byId["appletv"])
        assertEquals("market://launch?id=tv.twitch.android.app", byId["twitch"])
        assertEquals("market://launch?id=com.android.vending", byId["playstore"])
    }

    @Test
    fun linkFromUserInputTable() {
        val cases = listOf(
            "com.foo.bar" to "market://launch?id=com.foo.bar",
            "  com.foo.bar  " to "market://launch?id=com.foo.bar",
            "org.xbmc.kodi_2" to "market://launch?id=org.xbmc.kodi_2",
            "https://www.netflix.com/title" to "https://www.netflix.com/title",
            " https://www.youtube.com " to "https://www.youtube.com",
            "market://launch?id=com.foo.bar" to "market://launch?id=com.foo.bar",
            "" to null,
            "   " to null,
            "has space" to null,
            "com" to null,
            "com..foo" to null,
            "1com.foo" to null,
            "com.foo." to null,
        )
        cases.forEach { (input, expected) ->
            assertEquals("input=\"$input\"", expected, AppCatalog.linkFromUserInput(input))
        }
    }
}
