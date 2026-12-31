package app.sounddownloader

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The loaded sounds with their progress. Survives a restart of the app. */
class ListStore(context: Context) {
    private val file = File(context.filesDir, "list.json")
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "list").apply { isDaemon = true } }
    private val state = MutableStateFlow(load())
    val flow: StateFlow<List<SoundItem>> = state
    val items: List<SoundItem> get() = state.value

    private fun load(): List<SoundItem> =
        runCatching { if (file.isFile) soundItemsFromJson(file.readText()) else emptyList() }.getOrDefault(emptyList())

    /** Adds the sounds that are not in the list yet; returns how many were added. */
    fun add(new: List<SoundItem>): Int {
        val before = items.size
        change { old ->
            val known = old.mapTo(HashSet()) { it.key }
            old + new.filter { known.add(it.key) }
        }
        return items.size - before
    }

    fun update(key: String, change: (SoundItem) -> SoundItem) = change { list -> list.map { if (it.key == key) change(it) else it } }

    fun updateAll(change: (SoundItem) -> SoundItem) = change { list -> list.map(change) }

    fun clear() = change { emptyList() }

    private fun change(block: (List<SoundItem>) -> List<SoundItem>) {
        state.update(block)
        writer.execute {
            runCatching {
                val part = File(file.path + ".new")
                part.writeText(state.value.toJson())
                part.renameTo(file)
            }
        }
    }

    fun flush() {
        runCatching { writer.submit {}.get(2, TimeUnit.SECONDS) }
    }
}
