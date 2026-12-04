package ch.trancee.meshlink.internal

/**
 * Values by key in insertion order, also found by the index key [indexOf] gives each value (a value
 * whose index key is null is not indexed), so a lookup by index key needs no scan. Not thread-safe.
 */
internal class IndexedStore<V : Any>(
    private val indexOf: (V) -> String?,
) {
    private val byKey = LinkedHashMap<String, V>()
    private val byIndex = HashMap<String, MutableList<V>>()

    /** How many values are stored. */
    val size: Int get() = byKey.size

    /** The values, oldest first. */
    val values: Collection<V> get() = byKey.values

    /** The key of the oldest value; the store must not be empty. */
    val oldestKey: String get() = byKey.keys.first()

    /** The value under [key], if stored. */
    operator fun get(key: String): V? = byKey[key]

    /** Whether a value is stored under [key]. */
    operator fun contains(key: String): Boolean = key in byKey

    /** The values with index key [index], oldest first. */
    fun indexed(index: String): List<V> = byIndex[index].orEmpty()

    /** Stores [value] under [key], which must be free, as the newest. */
    fun put(
        key: String,
        value: V,
    ) {
        byKey[key] = value
        indexOf(value)?.let { byIndex.getOrPut(it) { mutableListOf() } += value }
    }

    /** Removes the value under [key], if stored. */
    fun remove(key: String) {
        val value = byKey.remove(key) ?: return
        val index = indexOf(value) ?: return
        val same = byIndex.getValue(index).apply { remove(value) }
        if (same.isEmpty()) byIndex -= index
    }

    /** Removes every value [gone] picks. */
    fun removeAll(gone: (V) -> Boolean) {
        byKey.filterValues(gone).keys.forEach(::remove)
    }

    /** Removes every value. */
    fun clear() {
        byKey.clear()
        byIndex.clear()
    }
}
