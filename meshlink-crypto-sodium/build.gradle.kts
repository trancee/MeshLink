import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension

plugins {
    id("meshlink.internal-library")
    id("meshlink.libsodium")
}

description =
    "Internal MeshLink libsodium binding with no API guarantee, outside the SemVer promise; depend on ch.trancee.meshlink:meshlink."

kotlin {
    extensions.configure<KotlinMultiplatformAndroidLibraryExtension> {
        optimization {
            consumerKeepRules.publish = true
            consumerKeepRules.file("consumer-rules.pro")
        }
    }
    sourceSets.commonMain.dependencies {
        api(project(":meshlink-core"))
    }
    // The vector runner and its shared test helpers (hex, ok, FixedClock).
    sourceSets.commonTest.dependencies {
        implementation(project(":meshlink-vectors"))
    }
}
