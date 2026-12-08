package dev.jdtech.jellyfin.utils

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadFilesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun incompleteAndEmptyFilesStayTemporary() {
        val partial = folder.newFile("episode.download").apply { writeBytes(ByteArray(5)) }
        assertNull(finalizeDownloadedFile(partial.path, 10))
        assertTrue(partial.exists())
        partial.writeBytes(ByteArray(0))
        assertNull(finalizeDownloadedFile(partial.path, null))
    }

    @Test
    fun aSuccessfulFileIsRenamedAndCanBeRecoveredAfterACrash() {
        val partial = folder.newFile("episode.download").apply { writeBytes(ByteArray(10)) }
        val completed = finalizeDownloadedFile(partial.path, 10)
        assertNotNull(completed)
        assertEquals("episode", completed!!.name)
        assertFalse(partial.exists())
        assertEquals(completed, finalizeDownloadedFile(partial.path, 10))
    }

    @Test
    fun finalizingNeverOverwritesAnExistingDownload() {
        val completed = folder.newFile("episode").apply { writeText("keep") }
        val partial = folder.newFile("episode.download").apply { writeText("other") }
        assertNull(finalizeDownloadedFile(partial.path, 5))
        assertEquals("keep", completed.readText())
        assertEquals("other", partial.readText())
    }

    @Test
    fun aMissingFileCannotBecomePlayable() {
        assertNull(finalizeDownloadedFile(folder.root.resolve("missing.download").path, 10))
    }
}
