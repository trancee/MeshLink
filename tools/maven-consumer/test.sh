#!/usr/bin/env bash
# Resolves the published MeshLink artifacts in a fresh Kotlin Multiplatform consumer, never from
# ~/.m2. On macOS, with no supplied repository, first publishes to a temporary Maven repository
# and checks the Android runtime and both iOS compile classpaths. On Linux, requires a supplied
# repository and checks the Android runtime classpath. On both hosts, delivers one message between
# two VirtualMesh nodes in a JVM test that can only load the shim shipped by meshlink-testing.
# Kotlin and AGP versions come from gradle/libs.versions.toml. Needs ANDROID_HOME.
#
# MESHLINK_REPO names an existing Maven repository (a directory or an https URL such as Maven Central)
# to consume instead of publishing; MESHLINK_VERSION names the version to consume (default: the
# meshlink.version in gradle.properties). The release workflow uses both (ADR 0019 decision 7).
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../.." && pwd)"
classpaths=(androidRuntimeClasspath:android)
ios_targets=""
case "$(uname -s):$(uname -m)" in
    Darwin:arm64)
        ios_targets=$'    iosArm64()\n    iosSimulatorArm64()'
        classpaths+=(iosArm64CompileKlibraries:iosarm64 iosSimulatorArm64CompileKlibraries:iossimulatorarm64)
        ;;
    Linux:x86_64)
        : "${MESHLINK_REPO:?set MESHLINK_REPO to the prebuilt Maven repository on Linux}"
        ;;
    *) echo "error: Maven consumer needs macOS arm64 or Linux x86_64" >&2; exit 1 ;;
esac
if [[ -z "${ANDROID_HOME:-}" ]]; then
    echo "error: set ANDROID_HOME to the Android SDK" >&2
    exit 1
fi
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
consumer="$work/consumer"
version="${MESHLINK_VERSION:-$(sed -n 's/^meshlink\.version=//p' "$root/gradle.properties")}"

if [[ -n "${MESHLINK_REPO:-}" ]]; then
    repo="$MESHLINK_REPO"
    [[ "$repo" == *://* ]] || repo="$(cd "$repo" && pwd)"
else
    repo="$work/repo"
    # Gradle's mavenLocal() honors maven.repo.local, so publishToMavenLocal writes into $repo.
    "$root/gradlew" -p "$root" --quiet publishToMavenLocal "-Dmaven.repo.local=$repo"
fi

python3 - "$repo" "$version" <<'PY'
import sys
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

repo, version = sys.argv[1].rstrip("/"), sys.argv[2]


def read(location):
    if "://" not in location:
        path = Path(location)
        return path.read_bytes() if path.is_file() else None
    try:
        with urllib.request.urlopen(location, timeout=60) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return None
        raise


ns = {"m": "http://maven.apache.org/POM/4.0.0"}
errors = []
for artifact in ("meshlink", "meshlink-core", "meshlink-crypto-sodium", "meshlink-testing"):
    location = f"ch/trancee/meshlink/{artifact}/{version}/{artifact}-{version}.pom"
    data = read(f"{repo}/{location}")
    if data is None:
        errors.append(f"{artifact}: no POM at {location}")
        continue
    p = ET.fromstring(data)
    text = lambda path: (p.findtext(path, namespaces=ns) or "").strip()
    for field in ("m:name", "m:description", "m:url", "m:developers/m:developer/m:id", "m:scm/m:url"):
        if not text(field):
            errors.append(f"{artifact}: POM lacks {field.replace('m:', '')}")
    if text("m:version") != version:
        errors.append(f"{artifact}: version {text('m:version')!r}, expected {version!r}")
    if (text("m:licenses/m:license/m:name"), text("m:licenses/m:license/m:url")) != (
        "The Unlicense",
        "https://unlicense.org",
    ):
        errors.append(f"{artifact}: license is not The Unlicense, https://unlicense.org")
if errors:
    sys.exit("\n".join(f"error: {e}" for e in errors))
print(f"POMs OK: 4 artifacts at {version}")
PY

catalog="$root/gradle/libs.versions.toml"
catalog_version() { sed -n "s/^$1 = \"\(.*\)\"$/\1/p" "$catalog"; }
kotlin="$(catalog_version kotlin)"
agp="$(catalog_version agp)"
compile_sdk="$(catalog_version android-compileSdk)"
min_sdk="$(catalog_version android-minSdk)"
# A catalog compileSdk such as 37.2 is an API level plus a minor API level, which AGP takes through release().
compile_api="${compile_sdk%%.*}"
compile_release="release($compile_api)"
if [[ "$compile_sdk" == *.* ]]; then
    compile_release="release($compile_api) { minorApiLevel = ${compile_sdk#*.} }"
fi

mkdir -p "$consumer"
cat > "$consumer/settings.gradle.kts" <<EOF
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven(url = uri("$repo")) }
            filter { includeGroup("ch.trancee.meshlink") }
        }
        google()
        mavenCentral()
    }
}
rootProject.name = "meshlink-maven-consumer"
EOF
classpath_names=$(printf '"%s", ' "${classpaths[@]%:*}")
mkdir "$work/empty-library-path"
cat > "$consumer/build.gradle.kts" <<EOF
import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryExtension
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.tasks.testing.Test

plugins {
    kotlin("multiplatform") version "$kotlin"
    id("com.android.kotlin.multiplatform.library") version "$agp"
}

kotlin {
    extensions.configure<KotlinMultiplatformAndroidLibraryExtension> {
        namespace = "ch.trancee.meshlink.consumer"
        compileSdk { version = $compile_release }
        minSdk = $min_sdk
        withHostTest {}
    }
$ios_targets
    sourceSets.commonMain.dependencies {
        implementation("ch.trancee.meshlink:meshlink:$version")
    }
    sourceSets.getByName("androidHostTest").dependencies {
        implementation("ch.trancee.meshlink:meshlink-testing:$version")
        implementation(kotlin("test"))
    }
}

tasks.withType<Test>().configureEach {
    // Keep an installed JNI library from satisfying System.loadLibrary instead of the packaged shim.
    systemProperty("java.library.path", "$work/empty-library-path")
}

// Prints every resolved MeshLink component of each classpath as "<configuration> <artifact>".
val classpaths = listOf(${classpath_names%, })
val resolved = classpaths.associateWith { name ->
    configurations.named(name).flatMap { it.incoming.artifacts.resolvedArtifacts }
}
tasks.register("meshLinkClasspaths") {
    val artifacts = resolved
    doLast {
        artifacts.forEach { (name, set) ->
            set.get()
                .map { it.id.componentIdentifier }
                .filterIsInstance<ModuleComponentIdentifier>()
                .filter { it.group == "ch.trancee.meshlink" }
                .map { it.module }
                .distinct()
                .forEach { println("\$name \$it") }
        }
    }
}
EOF
mkdir -p "$consumer/src/androidHostTest/kotlin"
cat > "$consumer/src/androidHostTest/kotlin/ConsumerDeliveryTest.kt" <<'EOF'
import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.ReceivedMessage
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendResult
import ch.trancee.meshlink.meshLinkConfig
import ch.trancee.meshlink.testing.VirtualMesh
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class ConsumerDeliveryTest {
    @Test
    fun deliversOneMessage() = runTest {
        val mesh = VirtualMesh(this)
        val config = meshLinkConfig(Preset.OfflineChat, SecurityProfile.Classical) { meshId = "Consumer mesh" }.build()
        val alice = mesh.node(config)
        val bob = mesh.node(config)
        val inbox = mutableListOf<ReceivedMessage>()
        backgroundScope.launch { bob.messages.collect { inbox += it } }
        mesh.connect(alice, bob)
        alice.start()
        bob.start()
        mesh.advance(30.seconds)

        val result = alice.send(alice.peers.value.single().nodeId, "Hello".encodeToByteArray())
        mesh.advance(30.seconds)

        assertEquals(DeliveryStatus.Delivered, (result as SendResult.Accepted).message.status.value)
        assertEquals("Hello", inbox.single().payload.decodeToString())
        alice.close()
        bob.close()
    }
}
EOF
echo "sdk.dir=$ANDROID_HOME" > "$consumer/local.properties"

output="$("$root/gradlew" -p "$consumer" --quiet meshLinkClasspaths)"
echo "$output"
missing=0
# Gradle module metadata redirects each artifact to its per-target variant, such as meshlink-core-android.
for entry in "${classpaths[@]}"; do
    classpath="${entry%%:*}"
    for artifact in meshlink meshlink-core meshlink-crypto-sodium; do
        if ! grep -qx "$classpath $artifact-${entry##*:}" <<<"$output"; then
            echo "error: $classpath lacks $artifact-${entry##*:}" >&2
            missing=1
        fi
    done
done
[[ $missing -eq 0 ]] || exit 1
echo "consumer OK: meshlink, meshlink-core and meshlink-crypto-sodium resolve on ${classpaths[*]%:*}"
"$root/gradlew" -p "$consumer" --quiet testAndroidHostTest
echo "consumer OK: a JVM host test loaded the packaged shim and delivered a message between two VirtualMesh nodes"
