package ch.trancee.meshlink.crypto.sodium

import java.io.File
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SodiumLibraryTest {
    private val missing = UnsatisfiedLinkError("no meshlink_sodium in java.library.path")
    private val loaded = mutableListOf<String>()
    private val requested = mutableListOf<String>()

    @Test
    fun aLibraryOnTheLibraryPathLoadsNothingElse() {
        // Act
        load(operatingSystem = "Mac OS X", architecture = "aarch64", onLibraryPath = true)

        // Assert
        assertEquals(emptyList(), loaded)
        assertEquals(emptyList(), requested)
    }

    @Test
    fun onAMacTheShimFromTheClasspathIsExtractedAndLoaded() {
        // Act
        load(operatingSystem = "Mac OS X", architecture = "aarch64", shim = SHIM)

        // Assert
        assertEquals(listOf("/ch/trancee/meshlink/crypto/sodium/host/macos-arm64/libmeshlink_sodium.dylib"), requested)
        val file = File(loaded.single())
        assertTrue(file.name.endsWith(".dylib"))
        assertContentEquals(SHIM, file.readBytes())
    }

    @Test
    fun onLinuxTheLinuxShimIsLoaded() {
        // Act
        load(operatingSystem = "Linux", architecture = "amd64", shim = SHIM)

        // Assert
        val resource = "/ch/trancee/meshlink/crypto/sodium/host/linux-x86_64/libmeshlink_sodium.so.bin"
        assertEquals(listOf(resource), requested)
        val file = File(loaded.single())
        assertTrue(file.name.endsWith(".so"))
        assertContentEquals(SHIM, file.readBytes())
    }

    @Test
    fun anotherHostFailsNamingTheSupportedHosts() {
        // Act
        val failure =
            assertFailsWith<UnsatisfiedLinkError> {
                load(operatingSystem = "Windows 11", architecture = "amd64", shim = SHIM)
            }

        // Assert
        assertContains(
            failure.message.orEmpty(),
            "host-test shims for macos-arm64 and linux-x86_64 only, not Windows 11 amd64",
        )
        assertSame(missing, failure.cause)
        assertEquals(emptyList(), loaded)
    }

    @Test
    fun anotherArchitectureOfASupportedSystemFails() {
        // Act
        val intelMac =
            assertFailsWith<UnsatisfiedLinkError> {
                load(operatingSystem = "Mac OS X", architecture = "x86_64", shim = SHIM)
            }
        val armLinux =
            assertFailsWith<UnsatisfiedLinkError> {
                load(operatingSystem = "Linux", architecture = "aarch64", shim = SHIM)
            }

        // Assert
        assertContains(intelMac.message.orEmpty(), "not Mac OS X x86_64")
        assertContains(armLinux.message.orEmpty(), "not Linux aarch64")
        assertEquals(emptyList(), loaded)
    }

    @Test
    fun aSupportedHostWithoutTheTestingLibraryFailsNamingIt() {
        // Act
        val failure =
            assertFailsWith<UnsatisfiedLinkError> {
                load(operatingSystem = "Linux", architecture = "amd64", shim = null)
            }

        // Assert
        assertContains(failure.message.orEmpty(), "add ch.trancee.meshlink:meshlink-testing to the test dependencies")
        assertSame(missing, failure.cause)
    }

    private fun load(
        operatingSystem: String,
        architecture: String,
        onLibraryPath: Boolean = false,
        shim: ByteArray? = null,
    ) = loadSodiumLibrary(
        loadLibrary = { if (!onLibraryPath) throw missing },
        load = { loaded += it },
        resource = { path: String ->
            requested += path
            shim?.inputStream() as InputStream?
        },
        operatingSystem = operatingSystem,
        architecture = architecture,
    )

    private companion object {
        val SHIM = byteArrayOf(1, 2, 3)
    }
}
