package art.anjing.interlude

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import art.anjing.interlude.data.AppCatalog
import art.anjing.interlude.data.AppEntry
import art.anjing.interlude.data.DefaultAccentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface FocusTarget {
    data object Inputs : FocusTarget
    data object Network : FocusTarget
    data object Settings : FocusTarget
    data class App(val id: String) : FocusTarget
}

internal data class FocusRequest(val target: FocusTarget, val id: Long)

internal enum class NetworkStatus { Offline, Wifi, Ethernet }

internal data class CatalogState(
    val apps: List<AppEntry> = emptyList(),
    val hiddenIds: Set<String> = emptySet(),
    val showHiddenApps: Boolean = false,
) {
    val homeApps: List<AppEntry> = apps.filterNot { it.id in hiddenIds }
    val hiddenApps: List<AppEntry> = apps.filter { it.id in hiddenIds }
    val displayedApps: List<AppEntry> = if (showHiddenApps) homeApps + hiddenApps else homeApps
    val hasSectionBreak: Boolean = showHiddenApps && homeApps.isNotEmpty() && hiddenApps.isNotEmpty()
}

internal data class HomeState(
    val catalog: CatalogState = CatalogState(),
    val isLoaded: Boolean = false,
    val focused: FocusTarget? = null,
    val lastAppId: String? = null,
    val focusRequest: FocusRequest? = null,
) {
    val apps: List<AppEntry> get() = catalog.apps
    val hiddenIds: Set<String> get() = catalog.hiddenIds
    val showHiddenApps: Boolean get() = catalog.showHiddenApps
    val homeApps: List<AppEntry> get() = catalog.homeApps
    val hiddenApps: List<AppEntry> get() = catalog.hiddenApps
    val displayedApps: List<AppEntry> get() = catalog.displayedApps
    val hasSectionBreak: Boolean get() = catalog.hasSectionBreak

    private val returnApp: AppEntry? =
        lastAppId?.let { id -> displayedApps.firstOrNull { it.id == id } }
            ?: displayedApps.firstOrNull()

    val returnAppId: String? get() = returnApp?.id

    val ambientColor: Int =
        ((focused as? FocusTarget.App)?.id?.let { id -> displayedApps.firstOrNull { it.id == id } }
            ?: returnApp)?.accentColor ?: DefaultAccentColor
}

internal class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val catalog = AppCatalog(application)
    private val mutableState = MutableStateFlow(HomeState())
    val state = mutableState.asStateFlow()
    private var refreshJob: Job? = null
    private var nextRequestId = 0L

    private fun requestFocus(target: FocusTarget) = FocusRequest(target, ++nextRequestId)

    private fun HomeState.withFocus(target: FocusTarget) = copy(
        focused = target,
        lastAppId = (target as? FocusTarget.App)?.id ?: lastAppId,
        focusRequest = null,
    )

    fun refresh(forceRefresh: Boolean = false) {
        if (forceRefresh) catalog.invalidate()
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val (apps, hidden) = withContext(Dispatchers.IO) {
                catalog.ordered(catalog.load()) to catalog.hiddenIds()
            }
            ensureActive()
            mutableState.update { state ->
                val showHidden = state.showHiddenApps && apps.any { it.id in hidden }
                val nextCatalog = if (apps === state.apps && hidden == state.hiddenIds && showHidden == state.showHiddenApps) {
                    state.catalog
                } else {
                    CatalogState(apps, hidden, showHidden)
                }
                val desired = if (state.isLoaded) state.focusRequest?.target ?: state.focused else null
                val valid = when (desired) {
                    null -> false
                    is FocusTarget.App -> nextCatalog.displayedApps.any { it.id == desired.id }
                    else -> true
                }
                val nextFocusRequest = when {
                    !valid -> requestFocus(nextCatalog.displayedApps.firstOrNull()?.let { FocusTarget.App(it.id) } ?: FocusTarget.Settings)
                    state.focusRequest != null -> state.focusRequest
                    desired is FocusTarget.App &&
                        state.displayedApps.indexOfFirst { it.id == desired.id } != nextCatalog.displayedApps.indexOfFirst { it.id == desired.id } ->
                        requestFocus(desired)
                    else -> null
                }
                state.copy(catalog = nextCatalog, isLoaded = true, focusRequest = nextFocusRequest)
            }
        }
    }

    fun onFocusChanged(target: FocusTarget) {
        mutableState.update { state ->
            if (!state.isLoaded || (state.focusRequest != null && state.focusRequest.target != target)) state
            else state.withFocus(target)
        }
    }

    fun onFocusRequestHandled(requestId: Long) {
        mutableState.update { state ->
            val pending = state.focusRequest ?: return@update state
            if (pending.id != requestId) state else state.withFocus(pending.target)
        }
    }

    fun recordLaunch(id: String) { catalog.markOpened(id) }

    fun setHidden(id: String, hidden: Boolean): String? {
        val before = mutableState.value
        val app = before.apps.firstOrNull { it.id == id } ?: return null
        if ((id in before.hiddenIds) == hidden) return null
        val home = before.homeApps
        val index = home.indexOfFirst { it.id == id }
        val target = if (hidden) {
            (home.getOrNull(index + 1) ?: home.getOrNull(index - 1))?.let { FocusTarget.App(it.id) }
                ?: FocusTarget.Settings
        } else {
            FocusTarget.App(id)
        }
        catalog.setHidden(id, hidden)
        mutableState.update { state ->
            val hiddenIds = catalog.hiddenIds()
            state.copy(
                catalog = state.catalog.copy(
                    hiddenIds = hiddenIds,
                    showHiddenApps = state.showHiddenApps && state.apps.any { it.id in hiddenIds },
                ),
                focusRequest = requestFocus(target),
            )
        }
        return "${if (hidden) "Removed from Home" else "Added to Home"}: ${app.label}"
    }

    fun toggleHiddenApps(): String? {
        val current = mutableState.value
        if (current.showHiddenApps) {
            mutableState.update { state ->
                val target = state.homeApps.firstOrNull()?.let { FocusTarget.App(it.id) } ?: FocusTarget.Settings
                state.copy(catalog = state.catalog.copy(showHiddenApps = false), focusRequest = requestFocus(target))
            }
            return null
        }
        val firstHidden = current.hiddenApps.firstOrNull() ?: return "All apps are already on Home"
        mutableState.update { state ->
            state.copy(
                catalog = state.catalog.copy(showHiddenApps = true),
                focusRequest = requestFocus(FocusTarget.App(firstHidden.id)),
            )
        }
        return null
    }

    fun onHome() {
        mutableState.update { state ->
            val apps = catalog.ordered(state.apps)
            val nextCatalog = if (apps === state.apps) state.catalog else state.catalog.copy(apps = apps)
            val target = nextCatalog.displayedApps.firstOrNull()?.let { FocusTarget.App(it.id) } ?: FocusTarget.Settings
            state.copy(catalog = nextCatalog, focusRequest = if (state.isLoaded) requestFocus(target) else null)
        }
    }
}
