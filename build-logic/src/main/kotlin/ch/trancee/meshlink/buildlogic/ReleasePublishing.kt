package ch.trancee.meshlink.buildlogic

import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.gradle.api.GradleException
import org.gradle.api.Project

/**
 * Turns on signing and Maven Central upload for the release workflow only (ADR 0019 decision 7). The
 * `meshlink.publish` Gradle property selects the mode; without it publications stay unsigned and local.
 *
 * - `signed`: every publication is signed. The dry run signs with a throwaway key and publishes to a
 *   local repository that tools/release/verify_release.py checks.
 * - `central`: also uploads to Maven Central and releases the deployment once it validates.
 *
 * The key and the Central token come from the `signingInMemoryKey`, `signingInMemoryKeyPassword`,
 * `mavenCentralUsername` and `mavenCentralPassword` properties (`ORG_GRADLE_PROJECT_` environment
 * variables in the workflow), never from files.
 */
internal fun Project.configureReleasePublishing(extension: MavenPublishBaseExtension) {
    when (val mode = providers.gradleProperty(PUBLISH_PROPERTY).orNull) {
        null -> {
            Unit
        }

        "signed" -> {
            extension.signAllPublications()
        }

        "central" -> {
            extension.signAllPublications()
            extension.publishToMavenCentral(automaticRelease = true)
        }

        else -> {
            throw GradleException("$PUBLISH_PROPERTY must be signed or central, not $mode")
        }
    }
}

private const val PUBLISH_PROPERTY = "meshlink.publish"
