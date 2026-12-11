package ch.trancee.meshlink.crypto.sodium

import java.io.File
import java.io.InputStream

/**
 * Loads `libmeshlink_sodium` once for every JNI binding of this module (ADR 0004 "Binding"). An app
 * finds it in its APK. A JVM host test finds it on `java.library.path` in this repository, or else in
 * the host shim that `meshlink-testing` carries as a resource (ticket 84).
 */
internal object SodiumLibrary {
    init {
        loadSodiumLibrary(
            loadLibrary = System::loadLibrary,
            load = System::load,
            resource = SodiumLibrary::class.java::getResourceAsStream,
            operatingSystem = System.getProperty("os.name"),
            architecture = System.getProperty("os.arch"),
        )
    }

    /** Runs the initializer above, once. */
    fun ensureLoaded() = Unit
}

/**
 * Tries [loadLibrary] first. If it fails, extracts this host's shim resource
 * (`/ch/trancee/meshlink/crypto/sodium/host/<host>/<file>`) to a temporary file and [load]s it by path.
 */
internal fun loadSodiumLibrary(
    loadLibrary: (String) -> Unit,
    load: (String) -> Unit,
    resource: (String) -> InputStream?,
    operatingSystem: String?,
    architecture: String?,
) {
    try {
        loadLibrary(LIBRARY)
        return
    } catch (missing: UnsatisfiedLinkError) {
        val (_, shim) =
            HOST_SHIMS.firstOrNull { (host, _) -> host.matches("$operatingSystem $architecture") }
                ?: throw failure(
                    "MeshLink ships host-test shims for macos-arm64 and linux-x86_64 only, " +
                        "not $operatingSystem $architecture",
                    missing,
                )
        val stream =
            resource("$RESOURCE_ROOT/$shim")
                ?: throw failure(
                    "to run MeshLink in a JVM test, add ch.trancee.meshlink:meshlink-testing to the test dependencies",
                    missing,
                )
        val file = File.createTempFile("libmeshlink_sodium", ".${shim.removeSuffix(".bin").substringAfterLast('.')}")
        file.deleteOnExit()
        stream.use { input -> file.outputStream().use(input::copyTo) }
        load(file.absolutePath)
    }
}

private fun failure(
    message: String,
    cause: UnsatisfiedLinkError,
) = UnsatisfiedLinkError("libmeshlink_sodium is not on java.library.path: $message").apply { initCause(cause) }

private const val LIBRARY = "meshlink_sodium"
private const val RESOURCE_ROOT = "/ch/trancee/meshlink/crypto/sodium/host"

/** `"<os.name> <os.arch>"` of each supported host, mapped to its shim resource. */
private val HOST_SHIMS =
    listOf(
        Regex("Mac.* aarch64") to "macos-arm64/libmeshlink_sodium.dylib",
        Regex("Linux amd64") to "linux-x86_64/libmeshlink_sodium.so.bin",
    )
