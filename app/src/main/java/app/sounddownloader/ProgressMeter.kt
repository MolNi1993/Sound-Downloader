package app.sounddownloader

/**
 * Overall progress of a run and the time it still needs. Each unit is one sound, or one ZIP file with
 * several sounds. The remaining time is made of two parts that behave differently: the data still to be
 * loaded at the measured speed, and the time each unit costs anyway (opening pages, pauses).
 */
class ProgressMeter(units: List<Part>, private val clock: () -> Long) {
    class Part(val key: String, val weight: Long)

    private val weights = LinkedHashMap<String, Long>()
    private val loaded = HashMap<String, Long>()
    private val finished = HashSet<String>()
    private val start = clock()
    private var transferMs = 0L
    private var transferBytes = 0L
    private var lastKey = ""
    private var lastTime = 0L
    private var lastDone = 0L
    private var best = 0f

    init {
        val known = units.filter { it.weight > 0 }
        val average = if (known.isEmpty()) DEFAULT_WEIGHT else known.sumOf { it.weight } / known.size
        units.forEach { weights[it.key] = if (it.weight > 0) it.weight else average }
    }

    @Synchronized
    fun transfer(key: String, done: Long, total: Long?) {
        val now = clock()
        if (lastKey == key && done >= lastDone) {
            transferMs += now - lastTime
            transferBytes += done - lastDone
        }
        lastKey = key
        lastTime = now
        lastDone = done
        if (total != null && total > 0) weights[key] = total
        loaded[key] = minOf(done, weights[key] ?: done)
    }

    /** The unit is over, whether it worked or not. */
    @Synchronized
    fun finish(key: String) {
        finished += key
        lastKey = ""
    }

    @Synchronized
    fun percent(): Float {
        val all = weights.values.sum()
        if (all <= 0) return 0f
        val done = weights.entries.sumOf { (key, weight) -> if (key in finished) weight else loaded[key] ?: 0L }
        // Sizes in the list are rounded; the display must never run backwards because of that.
        best = maxOf(best, (done * 100.0 / all).toFloat().coerceIn(0f, 100f))
        return best
    }

    fun elapsed(): Long = clock() - start

    @Synchronized
    fun remaining(): Long? {
        val open = weights.keys - finished
        if (open.isEmpty()) return 0
        if (transferMs < 1500 || transferBytes <= 0) return null
        val bytes = open.sumOf { (weights.getValue(it) - (loaded[it] ?: 0L)).coerceAtLeast(0) }
        val started = open.count { (loaded[it] ?: 0L) > 0 }
        val overhead = (elapsed() - transferMs).coerceAtLeast(0) / (finished.size + started).coerceAtLeast(1)
        return (bytes.toDouble() / transferBytes * transferMs).toLong() + overhead * (open.size - started)
    }

    companion object {
        private const val DEFAULT_WEIGHT = 3_000_000L
    }
}
