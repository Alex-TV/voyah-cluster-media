package ru.voboost.clustermedia.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ClusterMediaConfigTest {
    @Test
    fun parsesAllFields() {
        val config =
            ClusterMediaConfig
                .parse(
                    """
                    {"packages": ["ru.yandex.music", " com.spotify.music ", ""],
                     "text": {"enabled": false, "source_type": "A2DP"},
                     "cover": {"enabled": false}}
                    """.trimIndent(),
                ).getOrThrow()
        assertEquals(listOf("ru.yandex.music", "com.spotify.music"), config.packages)
        assertFalse(config.textEnabled)
        assertEquals("A2DP", config.sourceType)
        assertFalse(config.coverEnabled)
    }

    @Test
    fun parsesNotificationLog() {
        val config =
            ClusterMediaConfig
                .parse("""{"notification_log": {"enabled": true, "packages": ["ru.yandex.yandexnavi"]}}""")
                .getOrThrow()
        assertTrue(config.notificationLogEnabled)
        assertEquals(listOf("ru.yandex.yandexnavi"), config.notificationLogPackages)
    }

    @Test
    fun notificationLogIsOffByDefault() {
        assertFalse(ClusterMediaConfig.parse("{}").getOrThrow().notificationLogEnabled)
    }

    @Test
    fun parsesNaviAdapters() {
        val config =
            ClusterMediaConfig
                .parse(
                    """
                    {"navi": {"enabled": true, "unknown_icon": 0, "apps": [
                      {"package": "ru.yandex.yandexmaps", "maneuver_view": "nextManeuverViewTinted",
                       "icons": {"context_ra_turn_right": 3}},
                      {"maneuver_view": "no package"}]}}
                    """.trimIndent(),
                ).getOrThrow()
        assertTrue(config.naviEnabled)
        assertEquals(0, config.naviUnknownIcon)
        val app = config.naviApps.single()
        assertEquals("ru.yandex.yandexmaps", app.packageName)
        assertEquals("nextManeuverViewTinted", app.maneuverView)
        assertEquals("android.title", app.distanceExtra)
        assertEquals("android.text", app.roadExtra)
        assertEquals(mapOf("context_ra_turn_right" to 3), app.icons)
        assertEquals(null, app.screen)
    }

    @Test
    fun missingFieldsUseDefaults() {
        val config = ClusterMediaConfig.parse("{}").getOrThrow()
        assertEquals(ClusterMediaConfig(), config)
    }

    @Test
    fun invalidJsonFails() {
        assertTrue(ClusterMediaConfig.parse("{").isFailure)
    }

    @Test
    fun emptyPackageListAllowsAnyApp() {
        assertTrue(ClusterMediaConfig().isAllowed("any.app"))
    }

    @Test
    fun packageListFiltersApps() {
        val config = ClusterMediaConfig(packages = listOf("ru.yandex.music"))
        assertTrue(config.isAllowed("ru.yandex.music"))
        assertFalse(config.isAllowed("com.qinggan.app.music"))
    }

    @Test
    fun bundledConfigIsValid() {
        val config = ClusterMediaConfig.parse(File("src/main/assets/config.json").readText()).getOrThrow()
        assertTrue(config.isAllowed("ru.yandex.music"))
        assertEquals(ClusterMediaConfig.DEFAULT_SOURCE_TYPE, config.sourceType)
        val yandex = config.naviApps.first { it.packageName == "ru.yandex.yandexmaps" }
        assertEquals(3, yandex.icons["context_ra_turn_right"])
        assertEquals("text_maneuverballoon_distance", yandex.screen?.distance)
        assertEquals("ru.yandex.yandexmaps", config.naviClusterApp)
        assertEquals("ru.yandex.yandexmaps", config.widgetApp)
    }
}
