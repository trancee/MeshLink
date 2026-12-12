package ch.trancee.meshlink.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Lays out the libsodium JNI host shims as Java resources of `meshlink-testing`'s Android variant
 * (ticket 84): each host's exact shim file lands under `ch/trancee/meshlink/crypto/sodium/host/<host>/`,
 * where `meshlink-crypto-sodium`'s loader looks when `System.loadLibrary` fails in a JVM test. A build
 * finds its own host's shim; the release supplies the other through `-Pmeshlink.hostShims=DIR`.
 * When [required], every host must supply a nonempty shim file.
 */
abstract class PackageSodiumHostShims : DefaultTask() {
    @get:InputFiles
    // Both the host directory name and the file's location within it affect packaging.
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val shims: ConfigurableFileCollection

    @get:Input abstract val required: Property<Boolean>

    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction
    fun pack() {
        val directories = shims.files
        val sources =
            HOSTS.associateWith { target ->
                val filename = checkNotNull(target.shimFile)
                directories.firstNotNullOfOrNull { directory ->
                    if (directory.name != target.id) return@firstNotNullOfOrNull null
                    directory.resolve(filename).takeIf { it.isFile && it.length() > 0 }
                }
            }
        val missing = sources.filterValues { it == null }.keys
        if (required.get() && missing.isNotEmpty()) {
            throw GradleException(
                "no libsodium host shim for ${missing.joinToString { "${it.id}/${it.shimFile}" }}: build it on that host " +
                    "(${missing.joinToString { ":meshlink-crypto-sodium:buildSodiumJni${it.taskSuffix}" }}) " +
                    "and pass the parent of its directory with -Pmeshlink.hostShims=DIR",
            )
        }
        val root = output.get().asFile.resolve(RESOURCE_ROOT)
        root.deleteRecursively()
        sources.forEach { (target, source) ->
            if (source != null) {
                // AGP discards Java resource names ending in .so when assembling the AAR.
                val resourceName = if (target == LibsodiumTarget.LINUX_X86_64) "${source.name}.bin" else source.name
                source.copyTo(root.resolve(target.id).resolve(resourceName), overwrite = true)
            }
        }
    }

    internal companion object {
        const val RESOURCE_ROOT = "ch/trancee/meshlink/crypto/sodium/host"
        val HOSTS = listOf(LibsodiumTarget.MACOS_ARM64, LibsodiumTarget.LINUX_X86_64)
    }
}
