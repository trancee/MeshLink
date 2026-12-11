package ch.trancee.meshlink.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Constitution O9 and ADR 0006: a ticket is named as provenance, never as a promise. Finds forward phrases ("until
 * ticket N", "once ticket N", "ticket N will", "after ticket N lands", "deferred to ticket N") in Kotlin, Swift,
 * Python and Markdown files outside `.scratch` and reports each naming a ticket that is not open: one whose
 * `.scratch/<feature>/issues/<N>-<slug>.md` files all have a closed status (done, resolved, split, wontfix), or that
 * has no file. A phrase in double quotes is a quotation, and an ADR's `## Amendments` section is dated history.
 */
internal object TicketReferences {
    private val INCLUDES = listOf("**/*.kt", "**/*.kts", "**/*.swift", "**/*.py", "**/*.md")
    private val EXCLUDES =
        listOf(
            "**/build/**",
            "**/.gradle/**",
            "**/.kotlin/**",
            "**/.build/**",
            "**/.venv/**",
            "**/node_modules/**",
            ".scratch/**",
            "third_party/**",
        )

    /** The triage roles of `docs/agents/triage-labels.md` that mean work remains, and `blocked`. */
    private val OPEN_STATUSES =
        listOf("needs-triage", "needs-info", "ready-for-agent", "ready-for-human", "in-progress", "blocked")

    private const val ID = """\d+[a-z]?"""
    private const val IDS = """$ID(?:(?:,\s*|,?\s+(?:and|or)\s+)$ID)*"""
    private val FORWARD =
        Regex(
            """\b(?:until|once|deferred\s+to)\s+tickets?\s+($IDS)|\btickets?\s+($IDS)\s+will\b|\bafter\s+tickets?\s+($IDS)\s+lands?\b""",
            RegexOption.IGNORE_CASE,
        )
    private val TICKET_ID = Regex(ID)
    private val ISSUE_FILE = Regex("""^($ID)-.*\.md$""")
    private val STATUS = Regex("""^Status:\s*(.*)$""", RegexOption.MULTILINE)
    private const val AMENDMENTS = "## Amendments"

    fun configure(
        task: CheckTicketReferences,
        project: Project,
    ) {
        val directory = project.layout.projectDirectory
        task.root.set(directory)
        task.sources.from(
            project.fileTree(directory) {
                include(INCLUDES)
                exclude(EXCLUDES)
            },
        )
        task.issues.from(project.fileTree(directory) { include(".scratch/*/issues/*.md") })
    }

    /** The IDs of tickets with at least one issue file, keyed by path, whose status is open. */
    fun openTickets(issues: Map<String, String>): Set<String> =
        issues
            .mapNotNull { (path, text) ->
                val id = ISSUE_FILE.find(path.substringAfterLast('/'))?.groupValues?.get(1) ?: return@mapNotNull null
                val status =
                    STATUS
                        .find(text)
                        ?.groupValues
                        ?.get(1)
                        .orEmpty()
                id.takeIf { OPEN_STATUSES.any(status::startsWith) }
            }.toSet()

    /** Each (line, ticket ID) of a forward phrase naming a ticket outside [open], in source order. */
    fun violations(
        text: String,
        adr: Boolean,
        open: Set<String>,
    ): List<Pair<Int, String>> {
        var history = false
        return text.lines().flatMapIndexed { index, line ->
            if (adr && line.startsWith("## ")) history = line.trim() == AMENDMENTS
            if (history) return@flatMapIndexed emptyList()
            FORWARD
                .findAll(line)
                .filterNot { quoted(line, it.range.first) }
                .flatMap { match ->
                    TICKET_ID.findAll(
                        match.groups
                            .drop(1)
                            .first { it != null }!!
                            .value,
                    )
                }.map { it.value.lowercase() }
                .filterNot { it in open }
                .map { index + 1 to it }
                .toList()
        }
    }

    fun isAdr(path: String): Boolean = path.startsWith("docs/adr/")

    private fun quoted(
        line: String,
        offset: Int,
    ): Boolean {
        val before = line.substring(0, offset)
        return before.count { it == '"' } % 2 == 1 || before.count { it == '“' } > before.count { it == '”' }
    }
}

/** Fails on a forward reference ("until ticket N") to a ticket that is done or missing. */
@DisableCachingByDefault(because = "Scans source files; nothing to cache.")
abstract class CheckTicketReferences : DefaultTask() {
    @get:Internal abstract val root: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val issues: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val base = root.get().asFile
        val open = TicketReferences.openTickets(issues.files.associate { it.relativeTo(base).invariantSeparatorsPath to it.readText() })
        val problems =
            sources.files.sortedBy { it.relativeTo(base).invariantSeparatorsPath }.flatMap { file ->
                val path = file.relativeTo(base).invariantSeparatorsPath
                TicketReferences
                    .violations(file.readText(), TicketReferences.isAdr(path), open)
                    .map { (line, id) -> "$path:$line: ticket $id" }
            }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Forward references to tickets that are not open (Constitution O9):\n${problems.joinToString("\n")}",
            )
        }
    }
}
