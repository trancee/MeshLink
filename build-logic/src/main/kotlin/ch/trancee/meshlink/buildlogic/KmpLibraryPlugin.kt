package ch.trancee.meshlink.buildlogic

import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.testing.AbstractTestTask
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.time.Duration

/**
 * Configures a MeshLink module: the Android KMP library target with host tests, `iosArm64`,
 * `iosSimulatorArm64`, the JDK 21 toolchain, strict explicit API, the dependency-direction check and
 * the shared group and version of every MeshLink artifact.
 *
 * The Android namespace derives from the module path, so `:meshlink-crypto-sodium` becomes
 * `ch.trancee.meshlink.crypto.sodium` and `:meshlink` becomes `ch.trancee.meshlink`.
 */
class KmpLibraryPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        // Shared coordinates, so a published POM names its project dependencies correctly.
        project.group = MESHLINK_GROUP
        project.version = project.meshLinkVersion()
        with(project.pluginManager) {
            apply("org.jetbrains.kotlin.multiplatform")
            apply("com.android.kotlin.multiplatform.library")
            apply(DependencyDirectionPlugin::class.java)
            apply("org.jetbrains.kotlinx.kover")
            apply("dev.detekt")
        }
        SecurityFloors.apply(project)
        val versions = project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")

        fun version(alias: String): Int =
            versions
                .findVersion(alias)
                .get()
                .requiredVersion
                .toInt()

        project.extensions.configure(KotlinMultiplatformExtension::class.java) {
            jvmToolchain(version("jdk-toolchain"))
            explicitApi()
            compilerOptions { allWarningsAsErrors.set(true) }
            extensions.configure(KotlinMultiplatformAndroidLibraryExtension::class.java) {
                namespace = namespaceFor(project.path)
                val sdk = CompileSdk.parse(versions.findVersion("android-compileSdk").get().requiredVersion)
                compileSdk { version = release(sdk.apiLevel) { minorApiLevel = sdk.minorApiLevel } }
                minSdk = version("android-minSdk")
                withHostTest {}
            }
            iosArm64()
            iosSimulatorArm64()
            sourceSets.getByName("commonTest").dependencies {
                implementation(versions.findLibrary("kotlin-test").get())
            }
        }
        project.extensions.configure(DetektExtension::class.java) {
            buildUponDefaultConfig.set(true)
            config.from(
                project.rootProject.layout.projectDirectory
                    .file("config/detekt/detekt.yml"),
            )
        }
        val generated =
            project.layout.buildDirectory
                .dir("generated")
                .map { it.asFile }
        val detektSourceSets = project.tasks.withType(Detekt::class.java).matching { it.name.endsWith("SourceSet") }
        detektSourceSets.configureEach { exclude { it.file.startsWith(generated.get()) } }
        // Typed rules such as ForbiddenMethodCall need type resolution, which only the compilation
        // tasks have; detektMainAndroid analyses commonMain together with androidMain.
        project.tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) { dependsOn(detektSourceSets, "detektMainAndroid") }
        val testTimeout = testTaskTimeout(project.providers.gradleProperty(TEST_TIMEOUT_PROPERTY).orNull)
        project.tasks.withType(AbstractTestTask::class.java).configureEach { timeout.set(testTimeout) }
    }

    internal companion object {
        fun namespaceFor(path: String): String = "ch.trancee." + path.removePrefix(":").replace('-', '.')
    }
}

/**
 * The hang guard on every test task (ADR 0017 decision 13): 10 minutes, or the whole minutes in the
 * `meshlink.testTimeoutMinutes` property. Only the release workflow passes it, because the hosted macOS
 * runner needs longer than 10 minutes for the meshlink-testing iOS simulator suite.
 */
internal fun testTaskTimeout(minutes: String?): Duration {
    if (minutes == null) return DEFAULT_TEST_TASK_TIMEOUT
    val parsed = minutes.toLongOrNull()
    if (parsed == null || parsed <= 0) {
        throw GradleException("$TEST_TIMEOUT_PROPERTY must be a positive number of minutes, not '$minutes'")
    }
    return Duration.ofMinutes(parsed)
}

private val DEFAULT_TEST_TASK_TIMEOUT: Duration = Duration.ofMinutes(10)
private const val TEST_TIMEOUT_PROPERTY = "meshlink.testTimeoutMinutes"
