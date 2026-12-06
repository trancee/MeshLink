package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals

class ResultsFileTest {
    @Test
    fun aRunReplacesTheResultsAnEarlierRunWithTheSameIdLeft() {
        val directory = scratchDirectory()
        val earlier = resultsFile(directory, "run-1")
        earlier("""{"event":"done","result":"fail"}""")
        val again = resultsFile(directory, "run-1")

        again("""{"event":"start"}""")
        again("""{"event":"link"}""")

        assertEquals("{\"event\":\"start\"}\n{\"event\":\"link\"}\n", readResults(directory, "run-1.jsonl"))
    }
}

/** A new empty folder for one test. */
internal expect fun scratchDirectory(): String

/** The text of the file [name] in [directory]. */
internal expect fun readResults(
    directory: String,
    name: String,
): String
