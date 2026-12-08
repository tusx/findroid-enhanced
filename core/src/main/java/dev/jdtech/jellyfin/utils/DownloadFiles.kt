package dev.jdtech.jellyfin.utils

import java.io.File

/** Finalization is idempotent, checks the expected length, and never overwrites another file. */
fun finalizeDownloadedFile(path: String, expectedBytes: Long?): File? {
    val temporary = File(path)
    val destination = File(path.removeSuffix(".download"))
    val file = if (temporary.isFile) temporary else destination
    if (!file.isFile || file.length() <= 0L) return null
    if (expectedBytes != null && expectedBytes > 0L && file.length() != expectedBytes) return null
    if (file != destination) {
        if (destination.exists() || !file.renameTo(destination)) return null
    }
    return destination
}
