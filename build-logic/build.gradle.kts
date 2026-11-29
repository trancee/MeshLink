plugins {
    `kotlin-dsl`
}

kotlin {
    jvmToolchain(
        libs.versions.jdk.toolchain
            .get()
            .toInt(),
    )
}

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.android.gradle.plugin)
    implementation(libs.kover.gradle.plugin)
    implementation(libs.detekt.gradle.plugin)
    implementation(libs.spotless.gradle.plugin)
    implementation(libs.dokka.gradle.plugin)
    implementation(libs.skie.gradle.plugin)
    implementation(libs.maven.publish.gradle.plugin)
    implementation(libs.compose.compiler.gradle.plugin)
    // The plugin classpath of the main build is this runtime classpath; floors raise its vulnerable transitives (ADR 0005).
    val catalog = versionCatalogs.named("libs")
    catalog.libraryAliases.filter { it.startsWith("floor.") }.forEach { constraints.implementation(catalog.findLibrary(it).get()) }
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.junit4)
}

gradlePlugin {
    plugins {
        register("dependencyDirection") {
            id = "meshlink.dependency-direction"
            implementationClass = "ch.trancee.meshlink.buildlogic.DependencyDirectionPlugin"
        }
        register("changelog") {
            id = "meshlink.changelog"
            implementationClass = "ch.trancee.meshlink.buildlogic.ChangelogPlugin"
        }
        register("publishedLibrary") {
            id = "meshlink.published-library"
            implementationClass = "ch.trancee.meshlink.buildlogic.PublishedLibraryPlugin"
        }
        register("internalLibrary") {
            id = "meshlink.internal-library"
            implementationClass = "ch.trancee.meshlink.buildlogic.InternalLibraryPlugin"
        }
        register("buildInfo") {
            id = "meshlink.build-info"
            implementationClass = "ch.trancee.meshlink.buildlogic.BuildInfoPlugin"
        }
        register("root") {
            id = "meshlink.root"
            implementationClass = "ch.trancee.meshlink.buildlogic.RootPlugin"
        }
        register("robolectric") {
            id = "meshlink.robolectric"
            implementationClass = "ch.trancee.meshlink.buildlogic.RobolectricPlugin"
        }
        register("libsodium") {
            id = "meshlink.libsodium"
            implementationClass = "ch.trancee.meshlink.buildlogic.LibsodiumPlugin"
        }
        register("sodiumHostJni") {
            id = "meshlink.sodium-host-jni"
            implementationClass = "ch.trancee.meshlink.buildlogic.SodiumHostJniPlugin"
        }
        register("sodiumHostShims") {
            id = "meshlink.sodium-host-shims"
            implementationClass = "ch.trancee.meshlink.buildlogic.SodiumHostShimsPlugin"
        }
        register("specVectors") {
            id = "meshlink.spec-vectors"
            implementationClass = "ch.trancee.meshlink.buildlogic.SpecVectorsPlugin"
        }
        register("labApp") {
            id = "meshlink.lab-app"
            implementationClass = "ch.trancee.meshlink.buildlogic.LabAppPlugin"
        }
        register("kmpLibrary") {
            id = "meshlink.kmp-library"
            implementationClass = "ch.trancee.meshlink.buildlogic.KmpLibraryPlugin"
        }
    }
}
