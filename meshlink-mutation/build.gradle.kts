// PROTOTYPE (ticket 67): a jvm()-only KMP module over the library sources, included only with -Pmutflow.
// Never merge.
plugins {
    kotlin("multiplatform")
    id("io.github.anschnapp.mutflow") version "1.7.1"
}

val root = rootProject.layout.projectDirectory

kotlin {
    jvmToolchain(21)
    jvm()
    sourceSets {
        commonMain {
            kotlin.srcDirs(
                root.dir("meshlink-core/src/commonMain/kotlin"),
                root.dir("meshlink-crypto-sodium/src/commonMain/kotlin"),
                root.dir("meshlink/src/commonMain/kotlin"),
                root.dir("meshlink/build/generated/buildInfo/commonMain/kotlin"),
                root.dir("meshlink-testing/src/commonMain/kotlin"),
            )
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        jvmMain { kotlin.srcDir(root.dir("meshlink-crypto-sodium/src/androidMain/kotlin")) }
        jvmTest {
            kotlin.srcDirs(root.dir("meshlink/src/commonTest/kotlin"))
            dependencies { implementation(kotlin("test-junit5")) }
        }
    }
}

mutflow {
    targets.set(
        providers.gradleProperty("mutflow.targets").getOrElse("ch.trancee.meshlink.internal.RadioRegistry").split(","),
    )
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    dependsOn(":meshlink-crypto-sodium:buildSodiumJniMacosArm64")
    systemProperty("java.library.path", root.dir("meshlink-crypto-sodium/build/libsodium/jni/macos-arm64").asFile.path)
    filter { includeTestsMatching(providers.gradleProperty("mutflow.tests").getOrElse("*MutationTest")) }
}
tasks.named("compileKotlinJvm") { dependsOn(":meshlink:generateBuildInfo") }
