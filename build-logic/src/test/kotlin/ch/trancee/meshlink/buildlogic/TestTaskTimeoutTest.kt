package ch.trancee.meshlink.buildlogic

import org.gradle.api.GradleException
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TestTaskTimeoutTest {
    @Test
    fun withoutThePropertyEveryTestTaskGetsTenMinutes() {
        // Act
        val timeout = testTaskTimeout(null)

        // Assert
        assertEquals(Duration.ofMinutes(10), timeout)
    }

    @Test
    fun thePropertySetsTheTimeoutInMinutes() {
        // Act
        val timeout = testTaskTimeout("30")

        // Assert
        assertEquals(Duration.ofMinutes(30), timeout)
    }

    @Test
    fun aTimeoutThatIsNotAPositiveNumberOfMinutesFailsTheBuild() {
        // Act + Assert
        listOf("0", "-5", "30m", "").forEach { value ->
            assertFailsWith<GradleException>(value) { testTaskTimeout(value) }
        }
    }
}
