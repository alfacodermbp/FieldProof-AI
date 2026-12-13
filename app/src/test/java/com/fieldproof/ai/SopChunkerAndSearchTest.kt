package com.fieldproof.ai

import com.fieldproof.ai.data.rag.SopChunker
import org.junit.Assert.*
import org.junit.Test

class SopChunkerAndSearchTest {

    @Test
    fun `chunks markdown headings and page markers cleanly`() {
        val raw = """
            [Page 1]
            # Section 1: Barcode Verification
            Scan every label clearly under steady lighting.
            Never assume count from duplicate frame scans.

            [Page 2]
            # Section 2: Quarantine Rules
            Damaged cartons require SUSPECTED_DAMAGE human confirmation.
        """.trimIndent()

        val chunks = SopChunker.chunkDocument("doc-test", raw, maxChunkChars = 200)
        assertEquals(2, chunks.size)
        assertEquals("Section 1: Barcode Verification", chunks[0].sectionTitle)
        assertEquals(1, chunks[0].pageNumber)
        assertEquals("Section 2: Quarantine Rules", chunks[1].sectionTitle)
        assertEquals(2, chunks[1].pageNumber)
    }

    @Test
    fun `builds sanitized FTS match query and scores relevant chunks higher`() {
        val fts = SopChunker.buildFtsMatchQuery("damaged carton? quarantine!")
        assertEquals("damaged* OR carton* OR quarantine*", fts)

        val tokens = SopChunker.tokenizeQuery("quarantine damaged carton")
        val relevant = SopChunker.lexicalScore("Quarantine Rules", "Damaged cartons must go to quarantine bay.", tokens)
        val unrelated = SopChunker.lexicalScore("Break Room Policy", "Keep coffee station clean.", tokens)
        assertTrue(relevant > unrelated)
    }
}
