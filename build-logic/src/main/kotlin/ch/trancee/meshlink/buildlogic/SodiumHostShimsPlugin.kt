package ch.trancee.meshlink.buildlogic

import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Ships the libsodium JNI host shims in this module's Android artifact (ticket 84), so an app's JVM
 * host test that runs MeshLink finds one through `meshlink-crypto-sodium`'s loader. The shim of the
 * host Gradle runs on comes from `:meshlink-crypto-sodium`; `-Pmeshlink.hostShims=DIR` adds the
 * `<host>/` directories under DIR (relative to the repository root). With `meshlink.publish` set
 * every supported host must be present.
 */
class SodiumHostShimsPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val supplied = project.providers.gradleProperty(SUPPLIED_PROPERTY)
        val pack =
            project.tasks.register("packageSodiumHostShims", PackageSodiumHostShims::class.java) {
                description = "Lays out the libsodium JNI host shims as Java resources."
                shims.from(sodiumHostShim(project, RUNTIME_CLASSPATH))
                shims.from(
                    supplied
                        .map { dir ->
                            project.rootProject
                                .file(dir)
                                .listFiles()
                                .orEmpty()
                                .filter { it.isDirectory }
                        }.orElse(emptyList()),
                )
                required.set(
                    project.providers
                        .gradleProperty(PUBLISH_PROPERTY)
                        .map { true }
                        .orElse(false),
                )
                output.set(project.layout.buildDirectory.dir("generated/sodiumHostShims"))
            }
        project.extensions.configure(KotlinMultiplatformAndroidComponentsExtension::class.java) {
            onVariants { variant ->
                variant.sources.resources?.addGeneratedSourceDirectory(pack, PackageSodiumHostShims::output)
            }
        }
    }

    private companion object {
        const val RUNTIME_CLASSPATH = "androidRuntimeClasspath"
        const val SUPPLIED_PROPERTY = "meshlink.hostShims"
        const val PUBLISH_PROPERTY = "meshlink.publish"
    }
}
