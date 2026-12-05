plugins {
    id("meshlink.kmp-library")
    id("meshlink.sodium-host-jni")
    id("meshlink.spec-vectors")
}

description =
    "The MeshLink test-vector runner: crypto-sodium's tests and the lab app's crypto-bench run it; never published."

// Main, not test: the lab app runs the vectors on phones (ticket 26).
specVectors {
    sourceSet = "commonMain"
    files.from(
        rootProject.fileTree("docs/spec/vectors") {
            include("*.json")
            exclude("*.schema.json")
        },
    )
    vendored.from(rootProject.fileTree("third_party/vectors") { include("**/*.json", "cacophony/cacophony.txt") })
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(project(":meshlink-core"))
        implementation(project(":meshlink-crypto-sodium"))
        implementation(libs.kotlin.test)
    }
}
