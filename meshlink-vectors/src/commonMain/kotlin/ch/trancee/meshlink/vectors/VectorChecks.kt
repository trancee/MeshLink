package ch.trancee.meshlink.vectors

import kotlin.test.fail

/** The `<directory>/<file>` name of every embedded vector file, such as `vectors/handshake-hfs.json`. */
public val vectorFileNames: Set<String> get() = vectorFiles.keys

/**
 * Runs every test of each embedded vector file in [files] through its handlers (ADR 0017 decision 10)
 * and returns one line per file, such as `vectors/handshake-hfs.json: 4 valid, 3 invalid, 0 acceptable, 0 skipped`.
 *
 * @throws AssertionError naming the file, group and `tcId` of the first mismatch, or the files that
 *   aren't embedded.
 */
public fun checkVectorFiles(files: Set<String> = vectorFileNames): List<String> {
    val missing = files - vectorFileNames
    if (missing.isNotEmpty()) fail("not embedded: ${missing.sorted()}")
    val documents = files.sorted().associateWith { Json.parse(vectorFiles.getValue(it)()) }
    return VectorRunner(vectorSets, vectorSkips).run(documents).map(FileReport::toString)
}
