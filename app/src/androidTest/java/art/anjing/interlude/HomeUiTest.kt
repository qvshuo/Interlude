package art.anjing.interlude

import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun firstAppReceivesInitialFocusAndDpadMovesBetweenTiles() {
        val apps = compose.awaitApps().homeApps
        compose.appTile(apps.first().label).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.appTile(apps[1].label).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        compose.appTile(apps.first().label).assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.DirectionUp) }
        compose.onNodeWithContentDescription("Inputs").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.appTile(apps[1].label).assertIsFocused()
    }

    @Test fun gridUsesFiveColumnsAndDpadReachesTheThirdRow() {
        val template = compose.awaitApps().apps.first()
        val apps = List(11) { template.copy(id = "grid-$it", label = "Grid$it") }
        compose.setHomeContent {
            HomeState(
                catalog = CatalogState(apps = apps),
                isLoaded = true,
                focusRequest = FocusRequest(FocusTarget.App(apps.first().id), 1L),
            )
        }
        compose.waitForIdle()
        val firstRow = (0..4).map { compose.appTile("Grid$it").fetchSemanticsNode().boundsInRoot }
        assertTrue(firstRow.maxOf { it.top } - firstRow.minOf { it.top } < 30f)
        val settingsRight = compose.onNodeWithContentDescription("Settings").fetchSemanticsNode().boundsInRoot.right
        assertEquals(settingsRight, firstRow.last().right, 2f)
        assertTrue(compose.appTile("Grid5").fetchSemanticsNode().boundsInRoot.top > firstRow.maxOf { it.bottom })
        compose.appTile("Grid0").assertIsFocused()
        compose.onAllNodesWithText("Grid0").assertCountEquals(1)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.appTile("Grid5").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.appTile("Grid10").assertIsFocused()
    }

    @Test fun scrollingUpKeepsFocusedTileBelowTopFade() {
        val template = compose.awaitApps().apps.first()
        val apps = List(20) { template.copy(id = "scroll-$it", label = "Scroll$it") }
        compose.setHomeContent {
            HomeState(
                catalog = CatalogState(apps = apps),
                isLoaded = true,
                focusRequest = FocusRequest(FocusTarget.App(apps.first().id), 1L),
            )
        }
        compose.waitForIdle()
        val firstRowTop = compose.appTile("Scroll1").fetchSemanticsNode().boundsInRoot.top
        repeat(3) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
        }
        compose.appTile("Scroll15").assertIsFocused()
        repeat(2) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            compose.waitForIdle()
        }
        compose.appTile("Scroll5").assertIsFocused()
        val focusedTop = compose.appTile("Scroll5").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Focused tile scrolled into top fade ($focusedTop < $firstRowTop)", focusedTop >= firstRowTop - 20f)
    }

    @Test fun homeIntentResetsFocusButRefreshPreservesFocusedApp() {
        val apps = compose.awaitApps().homeApps
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.runOnUiThread { compose.model().refresh() }
        compose.waitForIdle()
        compose.appTile(apps[1].label).assertIsFocused()
        compose.runOnUiThread {
            compose.activity.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setClass(compose.activity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasContentDescription("Open ${apps.first().label}") and isFocused())
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.appTile(apps.first().label).assertIsFocused()
    }

    @Test fun hiddenSectionStartsItsOwnRowAtFiveColumnBoundaries() {
        val template = compose.awaitApps().apps.first()
        val state = mutableStateOf(HomeState())
        compose.setHomeContent { state.value }
        var requestId = 0L
        var emptyHomeFirstTop: Float? = null
        for (normalCount in listOf(0, 1, 5, 6)) {
            val apps = List(normalCount + 2) { template.copy(id = "section-$it", label = "Section$it") }
            compose.runOnUiThread {
                state.value = HomeState(
                    catalog = CatalogState(apps = apps, hiddenIds = apps.takeLast(2).map { it.id }.toSet(), showHiddenApps = true),
                    isLoaded = true,
                    focusRequest = FocusRequest(FocusTarget.App(apps[normalCount].id), ++requestId),
                )
            }
            compose.waitForIdle()
            val firstHidden = compose.appTile("Section$normalCount")
            firstHidden.assertIsFocused()
            if (normalCount == 0) {
                emptyHomeFirstTop = firstHidden.fetchSemanticsNode().boundsInRoot.top
                compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
                compose.onNodeWithContentDescription("Inputs").assertIsFocused()
            } else {
                if (normalCount == 1) {
                    val firstHomeTop = compose.appTile("Section0").fetchSemanticsNode().boundsInRoot.top
                    assertTrue(emptyHomeFirstTop!! <= firstHomeTop && firstHomeTop - emptyHomeFirstTop < 20f)
                }
                val normalBounds = compose.appTile("Section${normalCount - 1}").fetchSemanticsNode().boundsInRoot
                assertTrue(firstHidden.fetchSemanticsNode().boundsInRoot.top > normalBounds.bottom)
            }
        }
    }

    @Test fun restoringHiddenTileFromBelowTheViewportReturnsFocusToTheFirstRow() {
        val template = compose.awaitApps().apps.first()
        val apps = List(21) { template.copy(id = "restore-$it", label = "Restore$it") }
        val state = mutableStateOf(
            HomeState(
                catalog = CatalogState(apps = apps, hiddenIds = setOf(apps.first().id), showHiddenApps = true),
                isLoaded = true,
                focusRequest = FocusRequest(FocusTarget.App(apps[1].id), 1L),
            )
        )
        compose.setHomeContent { state.value }
        compose.waitForIdle()
        repeat(4) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
        }
        compose.appTile("Restore0").assertIsFocused()
        compose.runOnUiThread {
            state.value = state.value.copy(
                catalog = CatalogState(apps = apps),
                focused = FocusTarget.App(apps.first().id),
                focusRequest = FocusRequest(FocusTarget.App(apps.first().id), 2L),
            )
        }
        compose.waitForIdle()
        compose.appTile("Restore0").assertIsFocused().assertIsDisplayed()
        compose.appTile("Restore1").assertIsDisplayed()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithContentDescription("Inputs").assertIsFocused()
    }

    @Test fun explicitRemovedTargetBelowViewportReceivesInitialFocusAndReturnsHome() {
        val template = compose.awaitApps().apps.first()
        val apps = List(22) { template.copy(id = "range-$it", label = "Range$it") }
        val state = mutableStateOf(
            HomeState(
                catalog = CatalogState(apps = apps, hiddenIds = setOf(apps.last().id), showHiddenApps = true),
                isLoaded = true,
                focusRequest = FocusRequest(FocusTarget.App(apps.last().id), 1L),
            )
        )
        compose.setHomeContent { state.value }
        compose.waitForIdle()
        compose.appTile(apps.last().label).assertIsFocused().assertIsDisplayed()
        compose.runOnUiThread {
            state.value = state.value.copy(
                catalog = state.value.catalog.copy(showHiddenApps = false),
                focused = FocusTarget.App(apps.last().id),
                focusRequest = FocusRequest(FocusTarget.App(apps.first().id), 2L),
            )
        }
        compose.waitForIdle()
        compose.appTile(apps.first().label).assertIsFocused().assertIsDisplayed()
        compose.appTile(apps.last().label).assertDoesNotExist()
    }

    @Test fun ordinaryBackPreservesFocusAndRepeatedVisibilityUpdatesDoNotMoveIt() {
        val apps = compose.awaitApps().homeApps
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.runOnUiThread { compose.model().setHidden(apps.first().id, false) }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.waitForIdle()
        compose.appTile(apps[1].label).assertIsFocused()
        assertFalse(compose.activity.isFinishing)
    }

    @Test fun emptyHomeKeepsSettingsReachable() {
        val before = compose.awaitApps()
        try {
            compose.runOnUiThread { before.apps.forEach { compose.model().setHidden(it.id, true) } }
            compose.waitForIdle()
            assertEquals(FocusTarget.Settings, compose.model().state.value.focused)
            compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft); pressKey(Key.DirectionLeft) }
            compose.onNodeWithContentDescription("Inputs").assertIsFocused()
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            compose.onNodeWithContentDescription("Inputs").assertIsFocused()
        } finally {
            compose.runOnUiThread { before.apps.forEach { compose.model().setHidden(it.id, it.id in before.hiddenIds) } }
        }
    }

    @Test fun resumeReordersRecentlyOpenedAppsEvenWithoutAStop() {
        val app = compose.awaitApps().apps.last()
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.runOnUiThread { compose.model().recordLaunch(app.id) }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(5_000) { compose.model().state.value.apps.firstOrNull()?.id == app.id }
    }

    @Test fun rapidHomeIntentsRestoreFocusAndAmbientAfterReturningFromSettings() {
        val apps = compose.awaitApps().homeApps
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun home() {
            compose.runOnUiThread {
                compose.activity.startActivity(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setClass(compose.activity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        home()
        compose.waitForIdle()
        lateinit var homeActivity: MainActivity
        compose.runOnUiThread {
            homeActivity = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                .filterIsInstance<MainActivity>().single()
        }
        SystemClock.sleep(800)
        val before = automation.takeScreenshot()
        repeat(5) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.runOnUiThread { homeActivity.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
            compose.waitUntil(5_000) { !homeActivity.hasWindowFocus() }
            repeat(6) { home(); SystemClock.sleep(50) }
            compose.waitUntil(5_000) { homeActivity.hasWindowFocus() }
            compose.waitForIdle()
            compose.appTile(apps.first().label).assertIsFocused()
        }
        SystemClock.sleep(800)
        val after = automation.takeScreenshot()
        var difference = 0L
        var samples = 0
        for (y in before.height * 9 / 10 until before.height step 8) {
            for (x in before.width / 10 until before.width / 2 step 8) {
                val a = before.getPixel(x, y)
                val b = after.getPixel(x, y)
                for (shift in listOf(0, 8, 16)) {
                    difference += kotlin.math.abs(((a shr shift) and 255) - ((b shr shift) and 255))
                    samples++
                }
            }
        }
        before.recycle()
        after.recycle()
        assertTrue("Ambient background changed after rapid Home presses: ${difference.toDouble() / samples}", difference.toDouble() / samples < 1.0)
    }

    @Test fun inputActionOpensSystemPickerAndRestoresHeaderFocusOnBack() {
        compose.awaitApps()
        compose.waitUntil(5_000) { compose.activity.hasWindowFocus() }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp); pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertFalse(compose.activity.isFinishing)
        if (!compose.activity.hasWindowFocus()) {
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitUntil(5_000) { compose.activity.hasWindowFocus() }
        }
        compose.onNodeWithContentDescription("Inputs").assertIsFocused()
    }
}
