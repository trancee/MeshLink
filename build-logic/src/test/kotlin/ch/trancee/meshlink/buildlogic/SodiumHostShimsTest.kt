package ch.trancee.meshlink.buildlogic

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SodiumHostShimsTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun onlyTheExactShimFileLandsUnderEachHost() {
        // Arrange
        val built = shim("macos-arm64", "libmeshlink_sodium.dylib")
        val supplied = shim("linux-x86_64", "libmeshlink_sodium.so")
        supplied.resolve("libunused.so").writeText("not a packaged resource")

        // Act
        val out = run(listOf(built, supplied), required = true)

        // Assert
        assertEquals(
            listOf(
                "ch/trancee/meshlink/crypto/sodium/host/linux-x86_64/libmeshlink_sodium.so.bin",
                "ch/trancee/meshlink/crypto/sodium/host/macos-arm64/libmeshlink_sodium.dylib",
            ),
            out
                .walk()
                .filter(File::isFile)
                .map { it.relativeTo(out).invariantSeparatorsPath }
                .sorted()
                .toList(),
        )
    }

    @Test
    fun aMissingHostIsFineForLocalBuilds() {
        // Act
        val out = run(listOf(shim("macos-arm64", "libmeshlink_sodium.dylib")), required = false)

        // Assert
        assertEquals(1, out.walk().count(File::isFile))
    }

    @Test
    fun aMissingHostFailsWhenPublishing() {
        // Act
        val failure =
            assertFailsWith<GradleException> { run(listOf(shim("macos-arm64", "libmeshlink_sodium.dylib")), required = true) }

        // Assert
        assertContains(failure.message.orEmpty(), "no libsodium host shim for linux-x86_64")
        assertContains(failure.message.orEmpty(), ":meshlink-crypto-sodium:buildSodiumJniLinuxX8664")
        assertContains(failure.message.orEmpty(), "-Pmeshlink.hostShims")
    }

    @Test
    fun aMisnamedLinuxShimFailsWhenPublishing() {
        // Arrange
        val macos = shim("macos-arm64", "libmeshlink_sodium.dylib")
        val linux = shim("linux-x86_64", "libmeshlink-sodium.so")

        // Act
        val failure = assertFailsWith<GradleException> { run(listOf(macos, linux), required = true) }

        // Assert
        assertContains(failure.message.orEmpty(), "linux-x86_64/libmeshlink_sodium.so")
    }

    @Test
    fun anEmptyMacosShimFailsWhenPublishing() {
        // Arrange
        val macos = shim("macos-arm64", "libmeshlink_sodium.dylib")
        macos.resolve("libmeshlink_sodium.dylib").writeText("")
        val linux = shim("linux-x86_64", "libmeshlink_sodium.so")

        // Act
        val failure = assertFailsWith<GradleException> { run(listOf(macos, linux), required = true) }

        // Assert
        assertContains(failure.message.orEmpty(), "macos-arm64/libmeshlink_sodium.dylib")
    }

    private fun shim(
        host: String,
        file: String,
    ): File =
        temporaryFolder
            .newFolder()
            .resolve(host)
            .apply { mkdirs() }
            .also { it.resolve(file).writeText("shim") }

    private fun run(
        directories: List<File>,
        required: Boolean,
    ): File {
        val project = ProjectBuilder.builder().withProjectDir(temporaryFolder.newFolder()).build()
        val out = temporaryFolder.newFolder()
        project.tasks
            .register("shims", PackageSodiumHostShims::class.java) {
                shims.from(directories)
                this.required.set(required)
                output.set(out)
            }.get()
            .pack()
        return out
    }
}
