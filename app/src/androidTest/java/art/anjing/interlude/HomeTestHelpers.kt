package art.anjing.interlude

import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import art.anjing.interlude.ui.HomeScreen

internal typealias HomeRule = AndroidComposeTestRule<*, MainActivity>

internal fun SemanticsNodeInteractionsProvider.appTile(label: String): SemanticsNodeInteraction =
    onNodeWithContentDescription("Open $label")

internal fun HomeRule.model(): HomeViewModel = ViewModelProvider(activity)[HomeViewModel::class.java]

internal fun HomeRule.awaitApps(): HomeState {
    waitUntil(10_000) { model().state.value.isLoaded }
    waitForIdle()
    return model().state.value
}

internal fun HomeRule.focus(node: SemanticsNodeInteraction) {
    node.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
    waitForIdle()
}

internal fun HomeRule.hold(node: SemanticsNodeInteraction) {
    node.performSemanticsAction(SemanticsActions.OnLongClick) { it() }
    waitForIdle()
}

internal fun HomeRule.setHomeContent(readState: () -> HomeState) {
    runOnUiThread { activity.setContent { HomeScreen(readState(), NetworkStatus.Offline) } }
}
