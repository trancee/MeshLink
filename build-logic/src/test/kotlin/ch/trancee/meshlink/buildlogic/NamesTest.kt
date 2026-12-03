package ch.trancee.meshlink.buildlogic

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NamesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun kotlinAbbreviationsAndSingleLettersAreReported() {
        // Arrange
        val text =
            """
            val conn = open()
            val msgBuffer = ByteArray(1)
            try { run() } catch (e: Exception) { }
            for (i in 0 until 3) { }
            val (a, second) = pair
            items.map { x -> x }
            """.trimIndent()

        // Act
        val found = Names.violations(text, Names.Language.KOTLIN)

        // Assert
        assertEquals(listOf(1 to "conn", 2 to "msgBuffer", 3 to "e", 4 to "i", 5 to "a", 6 to "x"), found)
    }

    @Test
    fun fullNamesWordsAndSpecSymbolsPass() {
        // Arrange
        val text =
            """
            val connectionId = 1
            val id = 2
            val k = key // val tmp = 3
            val ok = true
            val text = "val buf = 1"
            /* val ctx = 4 */
            items.map { (first, second) -> first + second }
            const val ID = 8
            override fun getValue(thisRef: Any?, property: KProperty<*>) = value
            """.trimIndent()

        // Act
        val found = Names.violations(text, Names.Language.KOTLIN)

        // Assert
        assertEquals(emptyList(), found)
    }

    @Test
    fun swiftDeclarationsAreReported() {
        // Arrange
        val text =
            """
            let cfg = Config()
            var count = 0
            for p in peers { }
            do { try run() } catch let e { }
            peers.sorted { a, b in a < b }
            """.trimIndent()

        // Act
        val found = Names.violations(text, Names.Language.SWIFT)

        // Assert
        assertEquals(listOf(1 to "cfg", 3 to "p", 4 to "e", 5 to "a", 5 to "b"), found)
    }

    @Test
    fun pythonDeclarationsAreReported() {
        // Arrange
        val text =
            """
            def parse(s, count=1, *args, **kwargs):
                tmp = s
                if count == 1:
                    pass
                for i, line in enumerate(lines):
                    pass
                try:
                    pass
                except ValueError as e:
                    pass
                with open(path) as f:
                    pass
                keys = [c for c in table]
                size = len("x = 1")  # y = 2
                return sorted(lines, key=lambda v: v)
            """.trimIndent()

        // Act
        val found = Names.violations(text, Names.Language.PYTHON)

        // Assert
        assertEquals(listOf(1 to "s", 2 to "tmp", 5 to "i", 9 to "e", 11 to "f", 13 to "c", 15 to "v"), found)
    }

    @Test
    fun taskFailsWithPathAndLineAndPassesWhenClean() {
        // Arrange
        val root = temporaryFolder.newFolder()
        root.resolve("m/src/commonMain/kotlin/A.kt").apply { parentFile.mkdirs() }.writeText("val id = 1\nval conn = 2\n")
        root.resolve("tools/clean.py").apply { parentFile.mkdirs() }.writeText("count = 1\n")
        root.resolve("m/build/generated/B.kt").apply { parentFile.mkdirs() }.writeText("val x = 1\n")

        // Act
        val failure = assertFailsWith<GradleException> { task(root).check() }

        // Assert
        assertEquals(
            "Abbreviated or single-letter names (Constitution Q3):\nm/src/commonMain/kotlin/A.kt:2: conn",
            failure.message,
        )
    }

    private fun task(root: File): CheckNames {
        val project = ProjectBuilder.builder().withProjectDir(root).build()
        return project.tasks.register("gate", CheckNames::class.java) { Names.configure(this, project) }.get()
    }
}
