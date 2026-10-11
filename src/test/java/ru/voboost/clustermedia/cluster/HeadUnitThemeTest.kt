package ru.voboost.clustermedia.cluster

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeadUnitThemeTest {
    @Test
    fun lightThemeIsDay() {
        assertEquals(ClusterCategories.NAVI_THEME_DAY, HeadUnitTheme.naviThemeFor("simple"))
    }

    @Test
    fun otherThemesAreNight() {
        assertEquals(ClusterCategories.NAVI_THEME_NIGHT, HeadUnitTheme.naviThemeFor("default"))
        assertEquals(ClusterCategories.NAVI_THEME_NIGHT, HeadUnitTheme.naviThemeFor("golden"))
    }

    @Test
    fun unknownThemeIsNotSent() {
        assertNull(HeadUnitTheme.naviThemeFor(null))
        assertNull(HeadUnitTheme.naviThemeFor(""))
    }
}
