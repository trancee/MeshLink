package ch.trancee.meshlink.buildlogic

import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReleasePublishingTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun withoutThePropertyNothingIsSignedOrUploaded() {
        // Act
        val project = configured(mode = null)

        // Assert
        assertFalse(project.pluginManager.hasPlugin("signing"))
        assertEquals(emptyList(), repositories(project))
    }

    @Test
    fun signedSignsEveryPublicationWithoutUploading() {
        // Act
        val project = configured(mode = "signed")

        // Assert
        assertTrue(project.pluginManager.hasPlugin("signing"))
        assertEquals(emptyList(), repositories(project))
    }

    @Test
    fun centralSignsAndUploadsToMavenCentral() {
        // Act
        val project = configured(mode = "central")

        // Assert
        assertTrue(project.pluginManager.hasPlugin("signing"))
        assertEquals(listOf("mavenCentral"), repositories(project))
    }

    @Test
    fun anUnknownModeFailsTheBuild() {
        // Act
        val failure = assertFailsWith<GradleException> { configured(mode = "staging") }

        // Assert
        assertContains(failure.message.orEmpty(), "meshlink.publish must be signed or central, not staging")
    }

    private fun configured(mode: String?): Project {
        val root = temporaryFolder.newFolder()
        if (mode != null) root.resolve("gradle.properties").writeText("meshlink.publish=$mode\n")
        val project = ProjectBuilder.builder().withProjectDir(root).build()
        project.pluginManager.apply("com.vanniktech.maven.publish.base")
        project.configureReleasePublishing(project.extensions.getByType(MavenPublishBaseExtension::class.java))
        return project
    }

    private fun repositories(project: Project): List<String> =
        project.extensions
            .getByType(PublishingExtension::class.java)
            .repositories
            .map { it.name }
}
