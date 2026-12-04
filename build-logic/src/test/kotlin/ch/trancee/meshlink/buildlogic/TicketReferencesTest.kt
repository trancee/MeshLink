package ch.trancee.meshlink.buildlogic

import org.gradle.api.GradleException
import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TicketReferencesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    private val open = setOf("12", "35a")

    @Test
    fun aForwardPhraseNamingAClosedOrMissingTicketIsReported() {
        // Arrange
        val text =
            listOf(
                "// The cap stays " + "until ticket 53.",
                "Hello " + "once ticket 7 lands.",
                "Ticket 88 " + "will add it.",
                "Wiped " + "after ticket 9 lands.",
                "Parked, " + "deferred to ticket 40b.",
            ).joinToString("\n")

        // Act
        val found = TicketReferences.violations(text, adr = false, open = open)

        // Assert
        assertEquals(listOf(1 to "53", 2 to "7", 3 to "88", 4 to "9", 5 to "40b"), found)
    }

    @Test
    fun aForwardPhraseNamingAnOpenTicketPasses() {
        // Arrange
        val text = "Unbounded " + "until ticket 12; secured " + "once ticket 35a lands."

        // Act
        val found = TicketReferences.violations(text, adr = false, open = open)

        // Assert
        assertEquals(emptyList(), found)
    }

    @Test
    fun everyTicketOfAPluralPhraseIsChecked() {
        // Arrange
        val text = "No 2M support " + "until tickets 12, 32a and 32b."

        // Act
        val found = TicketReferences.violations(text, adr = false, open = open)

        // Assert
        assertEquals(listOf(1 to "32a", 1 to "32b"), found)
    }

    @Test
    fun provenanceAndQuotedPhrasesPass() {
        // Arrange
        val text =
            listOf(
                "Bounded by ticket 32, Q5.",
                "A retro after ticket 35 found it.",
                "a stale \"until " + "ticket 53\" comment",
            ).joinToString("\n")

        // Act
        val found = TicketReferences.violations(text, adr = false, open = open)

        // Assert
        assertEquals(emptyList(), found)
    }

    @Test
    fun anAdrAmendmentLineIsHistoryButItsDecisionIsChecked() {
        // Arrange
        val text =
            listOf(
                "## Decision",
                "Plain records " + "until ticket 29.",
                "## Amendments",
                "Then deferred " + "to ticket 29.",
                "Deferred " + "until ticket 29.",
            ).joinToString("\n")

        // Act
        val found = TicketReferences.violations(text, adr = true, open = open)

        // Assert
        assertEquals(listOf(2 to "29"), found)
    }

    @Test
    fun onlyATicketWithAnOpenStatusIsOpen() {
        // Arrange
        val issues =
            mapOf(
                "12-open.md" to "# A\n\nStatus: ready-for-agent\n",
                "13-blocked.md" to "# B\n\nStatus: blocked (by ticket 12)\n",
                "14-done.md" to "# C\n\nStatus: done\n",
                "15-split.md" to "# D\n\nStatus: split into [15a](15a-x.md)\n",
                "15a-x.md" to "# E\n\nStatus: needs-triage\n",
                "01-resolved.md" to "# F\n\nStatus: resolved\n",
                "notes.md" to "Status: ready-for-human\n",
            )

        // Act
        val found = TicketReferences.openTickets(issues)

        // Assert
        assertEquals(setOf("12", "13", "15a"), found)
    }

    @Test
    fun taskReportsPathLineAndTicketOutsideBuildAndAmendments() {
        // Arrange
        val root = temporaryFolder.newFolder()
        root.resolve(".scratch/build/issues/12-open.md").write("Status: ready-for-agent\n")
        root.resolve(".scratch/build/issues/53-done.md").write("Status: done\n")
        root.resolve("m/src/commonMain/kotlin/A.kt").write("// Waits " + "until ticket 12.\n// Capped " + "until ticket 53.\n")
        root.resolve("docs/adr/0001-x.md").write("## Amendments\n\nDeferred " + "until ticket 53.\n")
        root.resolve("m/build/generated/B.kt").write("// Capped " + "until ticket 53.\n")

        // Act
        val failure = assertFailsWith<GradleException> { task(root).check() }

        // Assert
        assertEquals(
            "Forward references to tickets that are not open (Constitution O9):\n" +
                "m/src/commonMain/kotlin/A.kt:2: ticket 53",
            failure.message,
        )
    }

    private fun File.write(text: String) = apply { parentFile.mkdirs() }.writeText(text)

    private fun task(root: File): CheckTicketReferences {
        val project = ProjectBuilder.builder().withProjectDir(root).build()
        return project.tasks
            .register("gate", CheckTicketReferences::class.java) { TicketReferences.configure(this, project) }
            .get()
    }
}
