package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.vectors.checkVectorFiles
import ch.trancee.meshlink.vectors.vectorFileNames
import kotlin.test.Test
import kotlin.test.assertEquals

class VectorFilesTest {
    @Test
    fun everyVectorFilePasses() {
        val reports = checkVectorFiles()

        reports.forEach(::println)
        assertEquals(vectorFileNames, reports.map { it.substringBefore(':') }.toSet())
    }
}
