@file:OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)

package ch.trancee.lab

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.stringWithContentsOfFile

internal actual fun scratchDirectory(): String = NSTemporaryDirectory() + "lab-results-" + NSUUID().UUIDString

internal actual fun readResults(
    directory: String,
    name: String,
): String = NSString.stringWithContentsOfFile("$directory/$name", NSUTF8StringEncoding, null).orEmpty()
