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
 * Constitution Q3: names are full words. Finds declared names in Kotlin, Swift and Python sources and reports
 * those shorter than three characters (outside [SHORT_NAMES]) or containing an abbreviated word ([ABBREVIATIONS]).
 * detekt's naming patterns check Kotlin parameters and properties from the syntax tree; this scan adds the
 * abbreviation words, catch and loop variables, Swift and Python.
 */
internal object Names {
    enum class Language { KOTLIN, SWIFT, PYTHON }

    private val INCLUDES = listOf("**/*.kt", "**/*.kts", "**/*.swift", "**/*.py")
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

    /** Two-letter words, `id`/`ID`/`io` and spec symbols: Noise `k`, `n`, `dh`, `ik`, `xx`; ML-KEM `ek`, `dk`, `ct`. */
    private val SHORT_NAMES =
        setOf(
            "_",
            "id",
            "ID",
            "io",
            "it",
            "ok",
            "at",
            "to",
            "of",
            "on",
            "up",
            "by",
            "as",
            "is",
            "k",
            "n",
            "dh",
            "ek",
            "dk",
            "ct",
            "ik",
            "xx",
        )

    /** Names an overridden platform signature fixes: Kotlin's `ReadWriteProperty` parameter. */
    private val PLATFORM_NAMES = setOf("thisRef")

    private val ABBREVIATIONS =
        setOf(
            "addr",
            "arr",
            "attr",
            "attrs",
            "btn",
            "buf",
            "buff",
            "calc",
            "cb",
            "cfg",
            "char",
            "chk",
            "cmd",
            "cnt",
            "conf",
            "conn",
            "ctx",
            "cur",
            "curr",
            "desc",
            "doc",
            "dst",
            "elem",
            "elems",
            "env",
            "err",
            "errs",
            "fn",
            "func",
            "hdr",
            "idx",
            "iter",
            "len",
            "lst",
            "mgr",
            "msg",
            "msgs",
            "num",
            "obj",
            "opt",
            "opts",
            "pkt",
            "pos",
            "prev",
            "proc",
            "ptr",
            "ref",
            "refs",
            "req",
            "res",
            "resp",
            "ret",
            "sb",
            "src",
            "str",
            "sz",
            "tmp",
            "ts",
            "util",
            "utils",
        )

    private val WORD = Regex("""[A-Z]?[a-z0-9]+|[A-Z]+(?![a-z])""")
    private val NAME = Regex("""[A-Za-z_]\w*""")
    private val TYPED_NAME = Regex("""^\s*(?:[A-Za-z_]\w*\s+)?([A-Za-z_]\w*)\s*(?::.*)?$""", RegexOption.DOT_MATCHES_ALL)

    private val KOTLIN_NAMES =
        listOf(
            Regex("""\b(?:val|var)\s+([A-Za-z_]\w*)"""),
            Regex("""\bcatch\s*\(\s*([A-Za-z_]\w*)"""),
            Regex("""\bfor\s*\(\s*([A-Za-z_]\w*)\s+in\b"""),
            Regex("""(?<![\w.@])([a-z_]\w*)\s*:\s*(?:[A-Z(@]|suspend\b)"""),
        )
    private val KOTLIN_LISTS =
        listOf(
            Regex("""\b(?:val|var)\s*\(([^)]*)\)"""),
            Regex("""\bfor\s*\(\s*\(([^)]*)\)\s+in\b"""),
            Regex("""\{\s*\(([^)]*)\)\s*->"""),
            Regex("""\{\s*([A-Za-z_][\w\s,:?.]*?)\s*->"""),
        )
    private val SWIFT_NAMES =
        listOf(
            Regex("""\b(?:let|var)\s+([A-Za-z_]\w*)"""),
            Regex("""\bfor\s+(?:case\s+let\s+)?([A-Za-z_]\w*)\s+in\b"""),
        )
    private val SWIFT_LISTS =
        listOf(
            Regex("""\b(?:func\s+\w+|init[?!]?)\s*(?:<[^>]*>)?\s*\(([^)]*)\)"""),
            Regex("""\b(?:let|var)\s*\(([^)]*)\)"""),
            Regex("""\bfor\s*\(([^)]*)\)\s+in\b"""),
            Regex("""\{\s*\(?([A-Za-z_][\w\s,]*?)\)?\s+in\b"""),
        )
    private val PYTHON_NAMES =
        listOf(
            Regex("""\bas\s+([A-Za-z_]\w*)"""),
            Regex("""([A-Za-z_]\w*)\s*:="""),
        )
    private val PYTHON_LISTS =
        listOf(
            Regex("""\bdef\s+\w+\s*\(([^)]*)\)"""),
            Regex("""\blambda\b([^:]*):"""),
            Regex("""\bfor\s+([\w\s,()]+?)\s+in\b"""),
        )
    private val PYTHON_ASSIGNMENT = Regex("""^[ \t]*([\w \t,()\[\]]+?)\s*(?::[^=\n]*)?(?:[-+*/%|&^@]|//|<<|>>|\*\*)?=(?!=)""")

    fun configure(
        task: CheckNames,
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
    }

    fun languageOf(fileName: String): Language? =
        when (fileName.substringAfterLast('.')) {
            "kt", "kts" -> Language.KOTLIN
            "swift" -> Language.SWIFT
            "py" -> Language.PYTHON
            else -> null
        }

    /** Every offending declared name as (line, name), in source order. */
    fun violations(
        text: String,
        language: Language,
    ): List<Pair<Int, String>> {
        val code = blankLiteralsAndComments(text, language)
        val names = sortedMapOf<Int, String>()
        val (single, lists) =
            when (language) {
                Language.KOTLIN -> KOTLIN_NAMES to KOTLIN_LISTS
                Language.SWIFT -> SWIFT_NAMES to SWIFT_LISTS
                Language.PYTHON -> PYTHON_NAMES to PYTHON_LISTS
            }
        single.forEach { pattern -> pattern.findAll(code).forEach { names[it.groups[1]!!.range.first] = it.groupValues[1] } }
        lists.forEach { pattern -> pattern.findAll(code).forEach { addListed(it.groups[1]!!, language, names) } }
        if (language == Language.PYTHON) addPythonAssignments(code, names)
        return names
            .filterValues(::isAbbreviated)
            .map { (offset, name) -> lineOf(code, offset) to name }
    }

    private fun addListed(
        group: MatchGroup,
        language: Language,
        names: MutableMap<Int, String>,
    ) {
        var offset = group.range.first
        for (item in group.value.split(',')) {
            val declaration =
                when (language) {
                    Language.PYTHON -> {
                        item
                            .substringBefore('=')
                            .substringBefore(':')
                            .trim()
                            .trimStart('*', '(')
                            .trimEnd(')')
                    }

                    else -> {
                        item
                    }
                }
            val match = if (language == Language.PYTHON) NAME.matchEntire(declaration) else TYPED_NAME.matchEntire(declaration)
            if (match == null) {
                // Not a declaration list (a `when` branch condition, a call): skip the whole group.
                if (language != Language.PYTHON) return
            } else {
                val name = match.groups.last { it != null }!!.value
                names[offset + item.indexOf(name)] = name
            }
            offset += item.length + 1
        }
    }

    private fun addPythonAssignments(
        code: String,
        names: MutableMap<Int, String>,
    ) {
        var depth = 0
        var lineStart = 0
        code.split('\n').forEach { line ->
            if (depth == 0) {
                PYTHON_ASSIGNMENT.find(line)?.let { addListed(it.groups[1]!!.shifted(lineStart), Language.PYTHON, names) }
            }
            depth += line.count { it in "([{" } - line.count { it in ")]}" }
            lineStart += line.length + 1
        }
    }

    private fun MatchGroup.shifted(by: Int) = MatchGroup(value, IntRange(range.first + by, range.last + by))

    private fun isAbbreviated(name: String): Boolean =
        if (name in PLATFORM_NAMES) {
            false
        } else if (name.length < 3) {
            name !in SHORT_NAMES
        } else {
            WORD.findAll(name).any { it.value.lowercase() in ABBREVIATIONS }
        }

    private fun lineOf(
        code: String,
        offset: Int,
    ) = 1 + (0 until offset).count { code[it] == '\n' }

    /** Replaces string contents and comments with spaces, keeping offsets and line breaks. */
    private fun blankLiteralsAndComments(
        text: String,
        language: Language,
    ): String {
        val output = StringBuilder(text)
        val lineComment = if (language == Language.PYTHON) "#" else "//"
        val quotes = if (language == Language.SWIFT) "\"" else "\"'"
        var index = 0

        fun blank(until: Int) {
            for (position in index until minOf(until, text.length)) if (text[position] != '\n') output[position] = ' '
            index = minOf(until, text.length)
        }
        while (index < text.length) {
            val character = text[index]
            when {
                text.startsWith(lineComment, index) -> {
                    blank(text.indexOf('\n', index).let { if (it < 0) text.length else it })
                }

                language != Language.PYTHON && text.startsWith("/*", index) -> {
                    blank(text.indexOf("*/", index + 2).let { if (it < 0) text.length else it + 2 })
                }

                character in quotes -> {
                    val triple = character.toString().repeat(3)
                    val end =
                        if (text.startsWith(triple, index)) {
                            text.indexOf(triple, index + 3).let { if (it < 0) text.length else it + 3 }
                        } else {
                            closingQuote(text, index, character)
                        }
                    blank(end)
                }

                else -> {
                    index++
                }
            }
        }
        return output.toString()
    }

    private fun closingQuote(
        text: String,
        start: Int,
        quote: Char,
    ): Int {
        var position = start + 1
        while (position < text.length && text[position] != quote && text[position] != '\n') {
            position += if (text[position] == '\\') 2 else 1
        }
        return minOf(position + 1, text.length)
    }
}

/** Fails on abbreviated or single-letter declared names in Kotlin, Swift and Python sources. */
@DisableCachingByDefault(because = "Scans source files; nothing to cache.")
abstract class CheckNames : DefaultTask() {
    @get:Internal abstract val root: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val base = root.get().asFile
        val problems =
            sources.files.sortedBy { it.relativeTo(base).invariantSeparatorsPath }.flatMap { file ->
                val path = file.relativeTo(base).invariantSeparatorsPath
                val language = Names.languageOf(file.name) ?: return@flatMap emptyList()
                Names.violations(file.readText(), language).map { (line, name) -> "$path:$line: $name" }
            }
        if (problems.isNotEmpty()) {
            throw GradleException("Abbreviated or single-letter names (Constitution Q3):\n${problems.joinToString("\n")}")
        }
    }
}
