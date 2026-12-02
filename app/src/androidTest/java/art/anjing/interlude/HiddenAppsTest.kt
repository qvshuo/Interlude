package art.anjing.interlude

import android.app.Application
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HiddenAppsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun holdWithRemote(node: SemanticsNodeInteraction) {
        compose.focus(node)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        try {
            SystemClock.sleep(ViewConfiguration.getLongPressTimeout().toLong() + 100)
            instrumentation.sendKeySync(
                KeyEvent(downTime, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1, 0, -1, 0, KeyEvent.FLAG_LONG_PRESS)
            )
        } finally {
            instrumentation.sendKeySync(KeyEvent(downTime, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        }
        compose.waitForIdle()
    }

    private fun restore(before: HomeState) {
        compose.runOnUiThread {
            before.apps.forEach { compose.model().setHidden(it.id, it.id in before.hiddenIds) }
            if (compose.model().state.value.showHiddenApps) compose.model().toggleHiddenApps()
            compose.model().onHome()
        }
        compose.waitForIdle()
    }

    @Test fun hideUsesNextThenPreviousAndRestoreFollowsTheApp() {
        val before = compose.awaitApps()
        val normal = before.homeApps
        try {
            compose.hold(compose.appTile(normal[0].label))
            compose.appTile(normal[0].label).assertDoesNotExist()
            compose.appTile(normal[1].label).assertIsFocused()
            compose.focus(compose.appTile(normal.last().label))
            compose.hold(compose.appTile(normal.last().label))
            compose.appTile(normal[normal.lastIndex - 1].label).assertIsFocused()
            compose.focus(compose.onNodeWithContentDescription("Settings"))
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            compose.appTile(normal[0].label).assertIsFocused()
            compose.hold(compose.appTile(normal[0].label))
            compose.appTile(normal[0].label).assertIsFocused()
            assertFalse(normal[0].id in compose.model().state.value.hiddenIds)
        } finally { restore(before) }
    }

    @Test fun hiddenSectionStartsNewRowAndBackPreservesIt() {
        val before = compose.awaitApps()
        val hidden = before.homeApps.first()
        try {
            compose.hold(compose.appTile(hidden.label))
            val order = compose.model().state.value.homeApps.map { it.id }
            compose.focus(compose.onNodeWithContentDescription("Settings"))
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            assertEquals(order, compose.model().state.value.homeApps.map { it.id })
            compose.appTile(hidden.label).assertIsFocused()
            val normalBounds = compose.appTile(before.homeApps[1].label).fetchSemanticsNode().boundsInRoot
            val hiddenBounds = compose.appTile(hidden.label).fetchSemanticsNode().boundsInRoot
            assertTrue(hiddenBounds.top > normalBounds.bottom)
            compose.focus(compose.appTile(hidden.label))
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitForIdle()
            compose.appTile(hidden.label).assertIsFocused()
            assertTrue(compose.model().state.value.showHiddenApps)
            assertFalse(compose.activity.isFinishing)
            compose.focus(compose.onNodeWithContentDescription("Settings"))
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            assertFalse(compose.model().state.value.showHiddenApps)
            compose.appTile(hidden.label).assertDoesNotExist()
            compose.appTile(before.homeApps[1].label).assertIsFocused()
            compose.focus(compose.onNodeWithContentDescription("Settings"))
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            assertTrue(compose.model().state.value.showHiddenApps)
        } finally { restore(before) }
    }

    @Test fun realLongPressDoesNotLaunchNextAppOrRepeatHide() {
        val before = compose.awaitApps()
        try {
            holdWithRemote(compose.appTile(before.homeApps.first().label))
            assertEquals(before.hiddenIds + before.homeApps.first().id, compose.model().state.value.hiddenIds)
            assertTrue(compose.activity.hasWindowFocus())
            compose.appTile(before.homeApps[1].label).assertIsFocused()
        } finally { restore(before) }
    }

    @Test fun settingsLongPressMovesFocusWithoutLaunchingOrRemovingAnotherApp() {
        val before = compose.awaitApps()
        val removed = before.apps.last()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
            Instrumentation.ActivityResult(0, null),
            true,
        )
        try {
            compose.runOnUiThread {
                before.apps.forEach { compose.model().setHidden(it.id, false) }
                compose.model().setHidden(removed.id, true)
            }
            compose.waitForIdle()
            repeat(3) { index ->
                holdWithRemote(compose.onNodeWithContentDescription("Settings"))
                val expanded = index % 2 == 0
                assertEquals(expanded, compose.model().state.value.showHiddenApps)
                val target = if (expanded) removed else compose.model().state.value.homeApps.first()
                compose.appTile(target.label).assertIsFocused().assertIsDisplayed()
                assertEquals(setOf(removed.id), compose.model().state.value.hiddenIds)
                assertEquals(0, monitor.hits)
                assertTrue(compose.activity.hasWindowFocus())
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            restore(before)
        }
    }

    @Test fun emptyModeDoesNotOpenAndModeIsNotPersisted() {
        val before = compose.awaitApps()
        try {
            compose.runOnUiThread { before.apps.forEach { compose.model().setHidden(it.id, false) } }
            compose.focus(compose.onNodeWithContentDescription("Settings"))
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            assertFalse(compose.model().state.value.showHiddenApps)
            compose.onNodeWithContentDescription("Settings").assertIsFocused()
            compose.runOnUiThread {
                compose.model().setHidden(before.apps.first().id, true)
                compose.model().toggleHiddenApps()
            }
            compose.waitForIdle()
            assertTrue(compose.model().state.value.showHiddenApps)
            val restarted = HomeViewModel(compose.activity.applicationContext as Application)
            compose.runOnUiThread { restarted.refresh() }
            compose.waitUntil(10_000) { restarted.state.value.isLoaded }
            assertFalse(restarted.state.value.showHiddenApps)
            assertTrue(before.apps.first().id in restarted.state.value.hiddenIds)
            compose.runOnUiThread { compose.model().onHome() }
            compose.waitForIdle()
            assertTrue(compose.model().state.value.showHiddenApps)
            compose.runOnUiThread { compose.model().toggleHiddenApps() }
            compose.waitForIdle()
            assertFalse(compose.model().state.value.showHiddenApps)
        } finally { restore(before) }
    }

    @Test fun allHiddenAppsCanBeShownAndRestoredFromSettings() {
        val before = compose.awaitApps()
        try {
            before.homeApps.forEach { compose.hold(compose.appTile(it.label)) }
            compose.onNodeWithContentDescription("Settings").assertIsFocused()
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            val first = before.apps.first()
            compose.appTile(first.label).assertIsFocused()
            compose.focus(compose.onNodeWithContentDescription("Settings"))
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            assertFalse(compose.model().state.value.showHiddenApps)
            compose.onNodeWithContentDescription("Settings").assertIsFocused()
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            compose.appTile(first.label).assertIsFocused()
            compose.hold(compose.appTile(first.label))
            assertEquals(listOf(first.id), compose.model().state.value.homeApps.map { it.id })
            compose.appTile(first.label).assertIsFocused()
        } finally { restore(before) }
    }

    @Test fun shortPressOnHiddenAppLaunchesWithoutRestoringIt() {
        val before = compose.awaitApps()
        val app = before.homeApps.first()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
            Instrumentation.ActivityResult(0, null),
            true,
        )
        try {
            compose.hold(compose.appTile(app.label))
            compose.focus(compose.onNodeWithContentDescription("Settings"))
            compose.hold(compose.onNodeWithContentDescription("Settings"))
            compose.focus(compose.appTile(app.label))
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.waitForIdle()
            assertEquals(1, monitor.hits)
            assertTrue(app.id in compose.model().state.value.hiddenIds)
            assertTrue(compose.model().state.value.showHiddenApps)
        } finally {
            instrumentation.removeMonitor(monitor)
            restore(before)
        }
    }
}
