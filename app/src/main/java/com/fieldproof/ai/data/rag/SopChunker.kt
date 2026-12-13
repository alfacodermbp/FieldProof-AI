package com.fieldproof.ai.data.rag

import com.fieldproof.ai.domain.model.SopSection
import kotlin.math.min

/**
 * Splits SOP documents into bounded, citeable sections preserving section titles and page numbers.
 */
object SopChunker {

    const val DEFAULT_MAX_CHUNK_CHARS = 650

    fun chunkDocument(
        documentId: String,
        rawText: String,
        maxChunkChars: Int = DEFAULT_MAX_CHUNK_CHARS
    ): List<SopSection> {
        if (rawText.isBlank()) return emptyList()

        val lines = rawText.replace("\r\n", "\n").replace('\r', '\n').lines()
        var currentTitle = "General Procedure"
        var currentPage: Int? = null
        val buffer = mutableListOf<String>()
        val rawBlocks = mutableListOf<Triple<String, Int?, String>>()

        fun flushBuffer() {
            val content = buffer.joinToString("\n").trim()
            if (content.isNotEmpty()) {
                rawBlocks += Triple(currentTitle, currentPage, content)
            }
            buffer.clear()
        }

        val pageMarkerRegex = Regex("""^\[Page\s+(\d+)]$""", RegexOption.IGNORE_CASE)
        val headingRegex = Regex("""^(#{1,4}\s+.+|(?:Section|Step|Clause)\s+\d+(?:\.\d+)?[:.\s-].+)$""", RegexOption.IGNORE_CASE)

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (buffer.isNotEmpty() && buffer.last().isNotEmpty()) {
                    buffer += ""
                }
                continue
            }

            val pageMatch = pageMarkerRegex.matchEntire(trimmed)
            if (pageMatch != null) {
                flushBuffer()
                currentPage = pageMatch.groupValues[1].toIntOrNull()
                continue
            }

            if (headingRegex.matches(trimmed)) {
                flushBuffer()
                currentTitle = trimmed.removePrefix("#").replace(Regex("^#+\\s*"), "").trim().take(120)
                continue
            }

            buffer += trimmed
        }
        flushBuffer()

        val sections = mutableListOf<SopSection>()
        var chunkIndex = 0
        for ((title, page, blockBody) in rawBlocks) {
            val paragraphs = blockBody.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotEmpty() }
            var currentChunk = StringBuilder()

            for (para in paragraphs) {
                if (para.length > maxChunkChars) {
                    if (currentChunk.isNotEmpty()) {
                        sections += SopSection(documentId, title, currentChunk.toString().trim(), page, chunkIndex++)
                        currentChunk = StringBuilder()
                    }
                    // Split oversized paragraph on sentence boundaries or fixed windows
                    var offset = 0
                    while (offset < para.length) {
                        val end = min(offset + maxChunkChars, para.length)
                        val slice = para.substring(offset, end).trim()
                        if (slice.isNotEmpty()) {
                            sections += SopSection(documentId, title, slice, page, chunkIndex++)
                        }
                        offset = end
                    }
                    continue
                }

                if (currentChunk.length + para.length + 2 > maxChunkChars && currentChunk.isNotEmpty()) {
                    sections += SopSection(documentId, title, currentChunk.toString().trim(), page, chunkIndex++)
                    currentChunk = StringBuilder()
                }
                if (currentChunk.isNotEmpty()) currentChunk.append("\n\n")
                currentChunk.append(para)
            }
            if (currentChunk.isNotEmpty()) {
                sections += SopSection(documentId, title, currentChunk.toString().trim(), page, chunkIndex++)
            }
        }
        return sections
    }

    fun tokenizeQuery(query: String): List<String> {
        return query
            .lowercase()
            .replace(Regex("[^a-z0-9_\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinct()
    }

    fun buildFtsMatchQuery(query: String): String? {
        val tokens = tokenizeQuery(query).take(8)
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" OR ") { "$it*" }
    }

    fun lexicalScore(sectionTitle: String, body: String, tokens: List<String>): Int {
        if (tokens.isEmpty()) return 0
        val titleLower = sectionTitle.lowercase()
        val bodyLower = body.lowercase()
        var score = 0
        for (token in tokens) {
            if (titleLower.contains(token)) score += 5
            if (bodyLower.contains(token)) score += 2
        }
        return score
    }
}
