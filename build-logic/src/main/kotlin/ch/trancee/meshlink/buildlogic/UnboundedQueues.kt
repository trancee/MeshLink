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
 * Constitution Q15: every production queue states its bound, so no main source set uses
 * `Channel.UNLIMITED`. The `meshlink-testing` harness may: VirtualAir models the air, not a queue
 * the library ships (ticket 100).
 */
internal object UnboundedQueues {
    /** Every main source set: `commonMain`, `androidMain`, `iosMain` and so on. */
    private const val MAIN_SOURCES = "*/src/*Main/**/*.kt"

    private const val HARNESS = "meshlink-testing/**"

    fun configure(
        task: CheckUnboundedQueues,
        project: Project,
    ) {
        task.root.set(project.layout.projectDirectory)
        task.sources.from(
            project.fileTree(project.layout.projectDirectory) {
                include(MAIN_SOURCES)
                exclude(HARNESS)
            },
        )
    }
}

/** Fails on `UNLIMITED` in a production source file. */
@DisableCachingByDefault(because = "Scans a few source files; nothing to cache.")
abstract class CheckUnboundedQueues : DefaultTask() {
    @get:Internal abstract val root: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val base = root.get().asFile
        val problems =
            sources.files.sorted().flatMap { file ->
                val path = file.relativeTo(base).invariantSeparatorsPath
                file.readLines().mapIndexedNotNull { index, line ->
                    "$path:${index + 1}: ${line.trim()}".takeIf { UNLIMITED.containsMatchIn(line) }
                }
            }
        if (problems.isNotEmpty()) {
            throw GradleException("Unbounded production queues (Constitution Q15):\n${problems.joinToString("\n")}")
        }
    }

    private companion object {
        val UNLIMITED = Regex("""\bUNLIMITED\b""")
    }
}
