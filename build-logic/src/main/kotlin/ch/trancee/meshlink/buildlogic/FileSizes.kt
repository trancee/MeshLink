package ch.trancee.meshlink.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Constitution D9: a maintained source or test file stays at 500 lines or fewer. A longer file is listed with its
 * current line count in `config/file-size-exceptions.txt` until it is split; the entry may not grow, and it goes
 * once the file is back under the limit. Generated files (`build/`) and vendored code (`third_party/`) are exempt.
 */
internal object FileSizes {
    const val LIMIT = 500
    const val LIST = "config/file-size-exceptions.txt"

    private val INCLUDES = listOf("**/*.kt", "**/*.kts", "**/*.swift", "**/*.py", "**/*.rs", "**/*.c", "**/*.h", "**/*.sh")
    private val EXCLUDES =
        listOf(
            "**/build/**",
            "**/.gradle/**",
            "**/.kotlin/**",
            "**/.build/**",
            "**/.venv/**",
            "**/node_modules/**",
            "**/target/**",
            ".scratch/**",
            "third_party/**",
        )
    private val ENTRY = Regex("""^(\S+)\s+(\d+)$""")

    fun configure(
        task: CheckFileSizes,
        project: Project,
    ) {
        val directory = project.layout.projectDirectory
        task.root.set(directory)
        task.list.set(directory.file(LIST))
        task.sources.from(
            project.fileTree(directory) {
                include(INCLUDES)
                exclude(EXCLUDES)
            },
        )
    }

    /** The listed line count of each path, failing on a line that is neither blank, a comment nor an entry. */
    fun entries(text: String): Map<String, Int> =
        text
            .lines()
            .withIndex()
            .filter { (_, line) -> line.isNotBlank() && !line.trimStart().startsWith("#") }
            .associate { (index, line) ->
                val match =
                    ENTRY.matchEntire(line.trim())
                        ?: throw GradleException("$LIST:${index + 1}: expected \"<path> <lines>\", was \"${line.trim()}\"")
                match.groupValues[1] to match.groupValues[2].toInt()
            }

    /** Each problem of [counts] (path to line count) against [listed] (path to allowed count), sorted by path. */
    fun problems(
        counts: Map<String, Int>,
        listed: Map<String, Int>,
    ): List<String> =
        (counts.keys + listed.keys).sorted().mapNotNull { path ->
            val lines = counts[path]
            val allowed = listed[path]
            when {
                allowed == null -> lines?.takeIf { it > LIMIT }?.let { "over the limit: $path has $it lines" }
                lines == null -> "stale: $path does not exist, remove its entry"
                lines <= LIMIT -> "stale: $path has $lines lines, remove its entry"
                lines > allowed -> "grew: $path has $lines lines, listed with $allowed"
                else -> null
            }
        }
}

/** Fails on a source file over 500 lines that the exceptions list doesn't allow, or on a stale entry. */
@DisableCachingByDefault(because = "Counts lines; nothing to cache.")
abstract class CheckFileSizes : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val list: RegularFileProperty

    @get:Internal abstract val root: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val base = root.get().asFile
        val counts = sources.files.associate { it.relativeTo(base).invariantSeparatorsPath to it.useLines { lines -> lines.count() } }
        val problems = FileSizes.problems(counts, FileSizes.entries(list.get().asFile.readText()))
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Source files over ${FileSizes.LIMIT} lines (Constitution D9, ${FileSizes.LIST}):\n${problems.joinToString("\n")}",
            )
        }
    }
}
