package ch.trancee.meshlink.buildlogic

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FileSizesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun anUnlistedLongFileFails() {
        // Arrange
        val root = sources("m/src/commonMain/kotlin/Long.kt" to 501, "m/src/commonMain/kotlin/Short.kt" to 500)

        // Act
        val failure = assertFailsWith<GradleException> { task(root, "").check() }

        // Assert
        assertEquals(
            "Source files over 500 lines (Constitution D9, config/file-size-exceptions.txt):\n" +
                "over the limit: m/src/commonMain/kotlin/Long.kt has 501 lines",
            failure.message,
        )
    }

    @Test
    fun aListedFileAtOrBelowItsCountPasses() {
        // Arrange
        val root = sources("m/src/commonMain/kotlin/A.kt" to 700, "tools/b.py" to 650)
        val list = "# comment\n\nm/src/commonMain/kotlin/A.kt 700\ntools/b.py 690\n"

        // Act
        task(root, list).check()

        // Assert: no exception.
    }

    @Test
    fun aListedFileThatGrewFails() {
        // Arrange
        val root = sources("m/src/commonMain/kotlin/A.kt" to 701)

        // Act
        val failure = assertFailsWith<GradleException> { task(root, "m/src/commonMain/kotlin/A.kt 700\n").check() }

        // Assert
        assertEquals(
            "Source files over 500 lines (Constitution D9, config/file-size-exceptions.txt):\n" +
                "grew: m/src/commonMain/kotlin/A.kt has 701 lines, listed with 700",
            failure.message,
        )
    }

    @Test
    fun anEntryForAShortOrMissingFileIsStale() {
        // Arrange
        val root = sources("m/src/commonMain/kotlin/A.kt" to 500)
        val list = "m/src/commonMain/kotlin/A.kt 600\nm/src/commonMain/kotlin/Gone.kt 800\n"

        // Act
        val failure = assertFailsWith<GradleException> { task(root, list).check() }

        // Assert
        assertEquals(
            "Source files over 500 lines (Constitution D9, config/file-size-exceptions.txt):\n" +
                "stale: m/src/commonMain/kotlin/A.kt has 500 lines, remove its entry\n" +
                "stale: m/src/commonMain/kotlin/Gone.kt does not exist, remove its entry",
            failure.message,
        )
    }

    @Test
    fun onlyMaintainedSourceFilesAreCounted() {
        // Arrange
        val root =
            sources(
                "m/build/generated/Big.kt" to 900,
                "third_party/libsodium/big.c" to 900,
                ".scratch/x/notes.py" to 900,
                "docs/spec/vectors/frames.json" to 900,
                "docs/guide.md" to 900,
            )

        // Act
        task(root, "").check()

        // Assert: no exception.
    }

    @Test
    fun aMalformedEntryFails() {
        // Arrange
        val root = sources()

        // Act
        val failure = assertFailsWith<GradleException> { task(root, "m/A.kt seven\n").check() }

        // Assert
        assertEquals("config/file-size-exceptions.txt:1: expected \"<path> <lines>\", was \"m/A.kt seven\"", failure.message)
    }

    private fun sources(vararg files: Pair<String, Int>): File {
        val root = temporaryFolder.newFolder()
        files.forEach { (path, lines) ->
            root.resolve(path).apply { parentFile.mkdirs() }.writeText("line\n".repeat(lines))
        }
        return root
    }

    private fun task(
        root: File,
        list: String,
    ): CheckFileSizes {
        root.resolve(LIST).apply { parentFile.mkdirs() }.writeText(list)
        val project = ProjectBuilder.builder().withProjectDir(root).build()
        return project.tasks
            .register("gate", CheckFileSizes::class.java) {
                FileSizes.configure(this, project)
            }.get()
    }

    private companion object {
        const val LIST = "config/file-size-exceptions.txt"
    }
}
