package art.anjing.interlude.data

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

internal object AppOrder {
    private val priorityOrder = mapOf(
        "com.gitvdemo.video" to 0,
        "com.cibn.tv" to 1,
        "com.ktcp.video" to 2,
        "com.hunantv.market" to 3,
    )

    private class SortKey<T>(
        val item: T,
        val id: String,
        val recent: Long,
        val priority: Int,
        val han: Boolean,
        val collation: CollationKey?,
        val trimmed: String,
    )

    fun <T> sort(items: List<T>, id: (T) -> String, label: (T) -> String, used: Map<String, Long>): List<T> {
        if (items.size <= 1) return items
        val collator = Collator.getInstance(Locale.SIMPLIFIED_CHINESE)
        val keys = items.map { item ->
            val pkg = id(item)
            val trimmed = label(item).trim()
            val han = trimmed.isNotEmpty() && Character.UnicodeScript.of(trimmed.codePointAt(0)) == Character.UnicodeScript.HAN
            SortKey(
                item = item,
                id = pkg,
                recent = used[pkg] ?: 0L,
                priority = priorityOrder[pkg] ?: priorityOrder.size,
                han = han,
                collation = if (han) collator.getCollationKey(trimmed) else null,
                trimmed = trimmed,
            )
        }
        keys.sortedWith { a, b ->
            val recent = b.recent.compareTo(a.recent)
            if (recent != 0) return@sortedWith recent
            val priority = a.priority.compareTo(b.priority)
            if (priority != 0) return@sortedWith priority
            val group = b.han.compareTo(a.han)
            if (group != 0) return@sortedWith group
            val name = if (a.han) a.collation!!.compareTo(b.collation!!)
            else a.trimmed.compareTo(b.trimmed, ignoreCase = true)
            if (name != 0) name else a.id.compareTo(b.id)
        }.let { sorted -> return sorted.map { it.item } }
    }

    fun nextTime(now: Long, previous: Collection<Long>): Long = maxOf(now, (previous.maxOrNull() ?: 0) + 1)
}
