package art.anjing.interlude

import android.content.ComponentName
import art.anjing.interlude.data.AppEntry
import art.anjing.interlude.data.DefaultAccentColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStateTest {
    private fun app(id: String, color: Int) = AppEntry(
        id = id,
        component = ComponentName(id, "$id.Main"),
        label = id,
        artwork = null,
        isBanner = false,
        accentColor = color,
    )

    @Test fun displayedAppsAlwaysPlacesHomeAppsBeforeHiddenApps() {
        val hiddenFirst = app("hidden-first", 0x111111)
        val homeSecond = app("home-second", 0x222222)
        val state = HomeState(
            catalog = CatalogState(apps = listOf(hiddenFirst, homeSecond), hiddenIds = setOf(hiddenFirst.id), showHiddenApps = true),
            isLoaded = true,
        )
        assertEquals(listOf("home-second"), state.homeApps.map { it.id })
        assertEquals(listOf("hidden-first"), state.hiddenApps.map { it.id })
        assertEquals(listOf("home-second", "hidden-first"), state.displayedApps.map { it.id })
        assertEquals("home-second", state.returnAppId)
    }

    @Test fun sectionBreakExistsOnlyWhenBothHomeAndHiddenAppsAreDisplayed() {
        val a = app("a", 0x111111)
        val b = app("b", 0x222222)
        assertFalse(CatalogState(listOf(a, b), setOf("a"), showHiddenApps = false).hasSectionBreak)
        assertFalse(CatalogState(listOf(a, b), setOf("a", "b"), showHiddenApps = true).hasSectionBreak)
        assertFalse(CatalogState(listOf(a, b), emptySet(), showHiddenApps = true).hasSectionBreak)
        assertTrue(CatalogState(listOf(a, b), setOf("a"), showHiddenApps = true).hasSectionBreak)
    }

    @Test fun returnAppIdAmbientColorAndCatalogReuseWorkAcrossFocusUpdates() {
        val a = app("a", 0x111111)
        val b = app("b", 0x222222)
        val c = app("c", 0x333333)
        val withLast = HomeState(
            catalog = CatalogState(apps = listOf(a, b, c), hiddenIds = setOf("c")),
            focused = FocusTarget.Settings,
            lastAppId = "b",
        )
        assertEquals("b", withLast.returnAppId)
        assertEquals(0x222222, withLast.ambientColor)

        val withFocusedApp = withLast.copy(focused = FocusTarget.App("a"))
        assertSame(withLast.catalog, withFocusedApp.catalog)
        assertEquals(0x111111, withFocusedApp.ambientColor)

        val withHiddenLast = withLast.copy(lastAppId = "c", focused = FocusTarget.Inputs)
        assertEquals("a", withHiddenLast.returnAppId)
        assertEquals(0x111111, withHiddenLast.ambientColor)

        val empty = HomeState(catalog = CatalogState(apps = listOf(a), hiddenIds = setOf("a")), lastAppId = "a")
        assertNull(empty.returnAppId)
        assertEquals(DefaultAccentColor, empty.ambientColor)
    }
}
