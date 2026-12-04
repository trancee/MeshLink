package ch.trancee.meshlink.buildlogic

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class UnboundedQueuesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun boundedQueuesAndTestSourcesPass() {
        // Arrange
        val root =
            sources(
                "m/src/commonMain/kotlin/A.kt" to "val queue = Channel<Int>(256)\n",
                "m/src/commonTest/kotlin/T.kt" to "val queue = Channel<Int>(Channel.UNLIMITED)\n",
                "meshlink-testing/src/commonMain/kotlin/VirtualAir.kt" to "val queue = Channel<Int>(Channel.UNLIMITED)\n",
            )

        // Act
        task(root).check()

        // Assert: no exception.
    }

    @Test
    fun anUnlimitedQueueInAMainSourceSetFailsTheCheck() {
        // Arrange
        val root =
            sources(
                "m/src/androidMain/kotlin/A.kt" to "import kotlinx.coroutines.channels.Channel.Factory.UNLIMITED\n",
                "m/src/iosMain/kotlin/B.kt" to "val x = 1\nval queue = Channel<Int>(capacity = Channel.UNLIMITED)\n",
            )

        // Act
        val failure = assertFailsWith<GradleException> { task(root).check() }

        // Assert
        val message = failure.message.orEmpty()
        assertContains(message, "m/src/androidMain/kotlin/A.kt:1: import kotlinx.coroutines.channels.Channel.Factory.UNLIMITED")
        assertContains(message, "m/src/iosMain/kotlin/B.kt:2: val queue = Channel<Int>(capacity = Channel.UNLIMITED)")
        assertFalse("meshlink-testing" in message)
    }

    private fun sources(vararg files: Pair<String, String>): File {
        val root = temporaryFolder.newFolder()
        files.forEach { (path, text) -> root.resolve(path).apply { parentFile.mkdirs() }.writeText(text) }
        return root
    }

    private fun task(root: File): CheckUnboundedQueues {
        val project = ProjectBuilder.builder().withProjectDir(root).build()
        return project.tasks
            .register("gate", CheckUnboundedQueues::class.java) {
                UnboundedQueues.configure(this, project)
            }.get()
    }
}
