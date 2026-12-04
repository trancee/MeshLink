package ch.trancee.meshlink.internal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

// A store found by key and by index key: the index follows every put and removal.
class IndexedStoreTest {
    // Values are "index:name"; a value without an index key is "name".
    private val store = IndexedStore<String> { it.substringBefore(':', "").ifEmpty { null } }

    @Test
    fun aValueRemovedBesideAnotherWithTheSameIndexKeyLeavesTheOtherIndexed() {
        // Arrange
        store.put("1", "a:first")
        store.put("2", "a:second")

        // Act
        store.remove("1")

        // Assert
        assertEquals(listOf("a:second"), store.indexed("a"))
        assertEquals(listOf("a:second"), store.values.toList())
    }

    @Test
    fun theLastValueRemovedUnderAnIndexKeyLeavesItEmpty() {
        // Arrange
        store.put("1", "a:only")

        // Act
        store.remove("1")

        // Assert
        assertEquals(emptyList(), store.indexed("a"))
        assertEquals(0, store.size)
    }

    @Test
    fun aValueWithoutAnIndexKeyIsStoredAndRemovedButNeverIndexed() {
        // Arrange
        store.put("1", "plain")

        // Act
        val stored = store["1"]
        store.remove("1")

        // Assert
        assertEquals("plain", stored)
        assertNull(store["1"])
    }

    @Test
    fun removingAKeyNotStoredChangesNothing() {
        // Arrange
        store.put("1", "a:kept")

        // Act
        store.remove("2")

        // Assert
        assertEquals(listOf("a:kept"), store.indexed("a"))
        assertEquals("1", store.oldestKey)
    }

    @Test
    fun removeAllDropsThePickedValuesFromBothViews() {
        // Arrange
        store.put("1", "a:drop")
        store.put("2", "b:keep")
        store.put("3", "a:keep")

        // Act
        store.removeAll { it.endsWith("drop") }

        // Assert
        assertEquals(listOf("a:keep"), store.indexed("a"))
        assertEquals(listOf("b:keep", "a:keep"), store.values.toList())
        assertFalse("1" in store)
    }

    @Test
    fun clearEmptiesBothViews() {
        // Arrange
        store.put("1", "a:gone")

        // Act
        store.clear()

        // Assert
        assertEquals(emptyList(), store.indexed("a"))
        assertEquals(0, store.size)
    }
}
