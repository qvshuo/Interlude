package art.anjing.interlude.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.util.Log
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

internal const val DefaultAccentColor: Int = 0xFF6486BE.toInt()

internal data class AppEntry(
    val id: String,
    val component: ComponentName,
    val label: String,
    val artwork: Bitmap?,
    val isBanner: Boolean,
    val accentColor: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class AppCatalog(private val context: Context) {
    private val preferences by lazy { context.getSharedPreferences("apps", Context.MODE_PRIVATE) }
    private val packageManager = context.packageManager

    private val loadMutex = Mutex()
    private val prefsLock = Any()
    private val invalidation = AtomicInteger()
    private val artworkDispatcher = Dispatchers.IO.limitedParallelism(4)

    private data class Record(val info: ResolveInfo, val component: ComponentName, val updated: Long, val label: String)
    private data class CacheSnapshot(
        val directory: List<Record>,
        val artwork: Map<ComponentName, Pair<Long, AppEntry>>,
        val apps: List<AppEntry>,
        val configuration: Configuration,
        val invalidation: Int,
        val packageSequence: Int,
    )
    private class OrderCache(val input: List<AppEntry>, val revision: Int, val output: List<AppEntry>)

    private var cache: CacheSnapshot? = null
    private var cachedHidden: Set<String>? = null
    private var cachedLaunches: Map<String, Long>? = null
    private var orderRevision = 0
    @Volatile private var orderCache: OrderCache? = null

    fun hiddenIds(): Set<String> = synchronized(prefsLock) {
        cachedHidden ?: preferences.getStringSet("hidden", emptySet())!!.toSet().also { cachedHidden = it }
    }

    fun setHidden(id: String, hidden: Boolean) = synchronized(prefsLock) {
        val current = hiddenIds()
        val next = if (hidden) current + id else current - id
        if (next != current) {
            cachedHidden = next
            preferences.edit { putStringSet("hidden", next) }
        }
    }

    private fun launchTimesLocked(): Map<String, Long> =
        cachedLaunches ?: preferences.all.mapNotNull { (key, value) ->
            if (key.startsWith("used:") && value is Long) key.removePrefix("used:") to value else null
        }.toMap().also { cachedLaunches = it }

    fun markOpened(id: String) = synchronized(prefsLock) {
        val current = launchTimesLocked()
        val time = AppOrder.nextTime(System.currentTimeMillis(), current.values)
        cachedLaunches = current + (id to time)
        orderRevision++
        preferences.edit { putLong("used:$id", time) }
    }

    fun ordered(apps: List<AppEntry>): List<AppEntry> {
        val (launches, rev) = synchronized(prefsLock) { launchTimesLocked() to orderRevision }
        orderCache?.let { if (it.revision == rev && (it.input === apps || it.output === apps)) return it.output }
        return AppOrder.sort(apps, AppEntry::id, AppEntry::label, launches).also {
            orderCache = OrderCache(apps, rev, it)
        }
    }

    fun invalidate() { invalidation.incrementAndGet() }

    suspend fun load(): List<AppEntry> = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val configuration = Configuration(context.resources.configuration)
            val current = cache
            val resourcesChanged = current != null && current.configuration != configuration
            val revision = invalidation.get()
            var sequence = current?.packageSequence ?: 0
            var changes = packageManager.getChangedPackages(sequence)
            val scan = current == null || resourcesChanged || revision != current.invalidation || changes != null
            if (!scan && current.apps.all { it.artwork != null }) return@withLock current.apps

            val records = if (scan) {
                var result: List<Record>
                do {
                    coroutineContext.ensureActive()
                    sequence = changes?.sequenceNumber ?: sequence
                    result = scanDirectory()
                    changes = packageManager.getChangedPackages(sequence)
                } while (changes != null)
                result
            } else {
                current.directory
            }

            val previousArtwork = if (current == null || resourcesChanged) emptyMap() else current.artwork
            val resolved = arrayOfNulls<AppEntry>(records.size)
            val uncached = ArrayList<Int>()
            for (i in records.indices) {
                val cached = cachedEntry(records[i], previousArtwork)
                if (cached != null) resolved[i] = cached else uncached.add(i)
            }
            if (uncached.size <= 1) {
                for (i in uncached) {
                    coroutineContext.ensureActive()
                    resolved[i] = readArtwork(records[i])
                }
            } else {
                coroutineScope {
                    val jobs = uncached.map { i -> i to async(artworkDispatcher) { readArtwork(records[i]) } }
                    for ((i, job) in jobs) resolved[i] = job.await()
                }
            }
            val apps = List(records.size) { i -> resolved[i]!! }

            val nextArtwork = HashMap<ComponentName, Pair<Long, AppEntry>>(apps.size)
            for (i in records.indices) {
                val entry = apps[i]
                if (entry.artwork != null) nextArtwork[records[i].component] = records[i].updated to entry
            }

            coroutineContext.ensureActive()
            if (scan) pruneUninstalled(records.mapTo(HashSet(records.size)) { it.component.packageName })
            val result = current?.apps?.takeIf { !scan && it == apps } ?: apps
            cache = CacheSnapshot(records, nextArtwork, result, configuration, revision, sequence)
            result
        }
    }

    private fun cachedEntry(record: Record, previousArtwork: Map<ComponentName, Pair<Long, AppEntry>>): AppEntry? {
        val cached = previousArtwork[record.component]?.takeIf { it.first == record.updated }?.second ?: return null
        return if (cached.label == record.label) cached else cached.copy(label = record.label)
    }

    private suspend fun scanDirectory(): List<Record> {
        val flags = PackageManager.ResolveInfoFlags.of(0)
        val tv = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), flags)
        val other = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), flags)
        return preferredEntries(tv, other).filter { it.activityInfo.packageName != context.packageName }.mapNotNull { info ->
            coroutineContext.ensureActive()
            val component = ComponentName(info.activityInfo.packageName, info.activityInfo.name)
            try {
                val updated = packageManager.getPackageInfo(component.packageName, PackageManager.PackageInfoFlags.of(0)).lastUpdateTime
                val label = try {
                    info.loadLabel(packageManager).toString().ifBlank { component.packageName }
                } catch (error: RuntimeException) {
                    Log.w("Interlude", "Cannot load label for ${component.packageName}", error)
                    component.packageName
                }
                Record(info, component, updated, label)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            } catch (error: SecurityException) {
                Log.w("Interlude", "Cannot access ${component.packageName}", error)
                null
            }
        }
    }

    private fun readArtwork(record: Record): AppEntry {
        var isBanner = false
        val image = try {
            val banner = record.info.activityInfo.loadBanner(packageManager)
            isBanner = banner != null && banner.intrinsicWidth > banner.intrinsicHeight
            (banner ?: record.info.loadIcon(packageManager))?.toArtwork(isBanner)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (error: RuntimeException) {
            Log.w("Interlude", "Cannot load artwork for ${record.component.packageName}", error)
            null
        }
        return AppEntry(
            id = record.component.packageName,
            component = record.component,
            label = record.label,
            artwork = image,
            isBanner = isBanner,
            accentColor = image?.extractAccentColor() ?: DefaultAccentColor,
        )
    }

    private fun pruneUninstalled(activeIds: Set<String>) {
        val candidates = synchronized(prefsLock) { (hiddenIds() + launchTimesLocked().keys) - activeIds }
        if (candidates.isEmpty()) return
        val removed = candidates.filter { id ->
            try {
                packageManager.getApplicationInfo(id, PackageManager.ApplicationInfoFlags.of(0))
                false
            } catch (_: PackageManager.NameNotFoundException) { true }
        }.toSet()
        if (removed.isNotEmpty()) synchronized(prefsLock) {
            val nextHidden = hiddenIds() - removed
            val currentLaunches = launchTimesLocked()
            val nextLaunches = currentLaunches - removed
            cachedHidden = nextHidden
            if (nextLaunches.size != currentLaunches.size) {
                cachedLaunches = nextLaunches
                orderRevision++
            }
            preferences.edit {
                putStringSet("hidden", nextHidden)
                removed.forEach { remove("used:$it") }
            }
        }
    }
}

internal fun Drawable.toArtwork(banner: Boolean): Bitmap {
    val maxWidth = if (banner) 384 else 128
    val maxHeight = if (banner) 216 else 128
    val sourceWidth = intrinsicWidth.takeIf { it > 0 } ?: maxWidth
    val sourceHeight = intrinsicHeight.takeIf { it > 0 } ?: maxHeight
    val scale = minOf(maxWidth.toFloat() / sourceWidth, maxHeight.toFloat() / sourceHeight)
    val width = (sourceWidth * scale).roundToInt().coerceIn(1, maxWidth)
    val height = (sourceHeight * scale).roundToInt().coerceIn(1, maxHeight)
    return createBitmap(width, height).also {
        setBounds(0, 0, width, height)
        draw(Canvas(it))
    }
}

private fun Bitmap.extractAccentColor(): Int {
    val row = IntArray(width)
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0
    for (y in 0 until height step 8) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (x in 0 until width step 8) {
            val pixel = row[x]
            val a = (pixel ushr 24) and 0xFF
            val r = (pixel ushr 16) and 0xFF
            val g = (pixel ushr 8) and 0xFF
            val b = pixel and 0xFF
            val max = maxOf(r, g, b)
            if (a > 128 && max > 50 && max - minOf(r, g, b) > 25) {
                red += r
                green += g
                blue += b
                count++
            }
        }
    }
    return if (count == 0) DefaultAccentColor
    else Color.rgb((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}

internal fun preferredEntries(tv: List<ResolveInfo>, launcher: List<ResolveInfo>): List<ResolveInfo> =
    (tv.sortedBy { it.activityInfo.name } + launcher.sortedBy { it.activityInfo.name })
        .distinctBy { it.activityInfo.packageName }
