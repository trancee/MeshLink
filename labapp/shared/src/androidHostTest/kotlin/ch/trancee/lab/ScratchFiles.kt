package ch.trancee.lab

import java.io.File
import java.nio.file.Files

internal actual fun scratchDirectory(): String = Files.createTempDirectory("lab-results").toString()

internal actual fun readResults(
    directory: String,
    name: String,
): String = File(directory, name).readText()
