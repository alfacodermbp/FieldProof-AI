package com.fieldproof.ai.data.rag

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.Inflater

data class ParsedSopFile(
    val title: String,
    val sourceType: String,
    val bodyText: String
)

/**
 * Safely validates and extracts text from imported SOP files (.txt, .md, and text-based .pdf).
 * Enforces file size and MIME/header validation against malformed or binary files.
 */
class SopDocumentParser(private val context: Context) {

    companion object {
        const val MAX_SOP_FILE_BYTES = 5L * 1024 * 1024 // 5 MB
    }

    fun parseUri(uri: Uri): Result<ParsedSopFile> = runCatching {
        val resolver = context.contentResolver
        val fileName = resolveDisplayName(uri) ?: "sop_document"
        val mime = resolver.getType(uri).orEmpty().lowercase()

        val bytes = resolver.openInputStream(uri)?.use { stream ->
            readBoundedBytes(stream, MAX_SOP_FILE_BYTES)
        } ?: error("Unable to open selected SOP document.")

        if (bytes.isEmpty()) error("Selected SOP document is empty.")

        val isPdf = fileName.endsWith(".pdf", ignoreCase = true) ||
            mime.contains("pdf") ||
            hasPdfMagicBytes(bytes)

        val title = fileName.substringBeforeLast('.').ifBlank { "Imported SOP" }

        if (isPdf) {
            if (!hasPdfMagicBytes(bytes)) {
                error("Selected PDF file does not have a valid %PDF header.")
            }
            val extracted = extractTextFromPdfBytes(bytes)
            if (extracted.isBlank()) {
                error("PDF appears scanned or encrypted without selectable text streams. Please import a text-based PDF, .txt, or .md file.")
            }
            ParsedSopFile(title = title, sourceType = "PDF", bodyText = extracted)
        } else {
            val allowedExt = fileName.endsWith(".txt", ignoreCase = true) ||
                fileName.endsWith(".md", ignoreCase = true) ||
                mime.startsWith("text/") ||
                mime.isBlank()
            if (!allowedExt) {
                error("Unsupported SOP file type ($mime). Use .txt, .md, or a text-based .pdf.")
            }
            if (!looksLikeUtf8Text(bytes)) {
                error("File contains binary data rather than UTF-8 plain text.")
            }
            val text = String(bytes, StandardCharsets.UTF_8)
                .replace("\uFEFF", "")
                .replace("\u0000", "")
                .trim()
            if (text.isBlank()) error("SOP text file contains no readable content.")
            val sourceType = if (fileName.endsWith(".md", ignoreCase = true)) "MARKDOWN" else "TEXT"
            ParsedSopFile(title = title, sourceType = sourceType, bodyText = text)
        }
    }

    internal fun extractTextFromPdfBytes(bytes: ByteArray): String {
        val latin = String(bytes, StandardCharsets.ISO_8859_1)
        val extractedPages = mutableListOf<String>()

        // 1. Decompress FlateDecode content streams where present and extract PDF text operators
        val streamRegex = Regex("""stream\r?\n([\s\S]*?)\r?\n?endstream""")
        val chunksToScan = mutableListOf<String>()

        streamRegex.findAll(latin).forEach { match ->
            val streamText = match.groupValues[1]
            val streamBytes = streamText.toByteArray(StandardCharsets.ISO_8859_1)
            val inflated = tryInflate(streamBytes)
            chunksToScan += if (inflated != null) {
                String(inflated, StandardCharsets.ISO_8859_1)
            } else {
                streamText
            }
        }
        // Also scan uncompressed inline text blocks if stream regex missed short sections
        chunksToScan += latin

        val literalStringRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj""")
        val tjArrayRegex = Regex("""\[([^\]]+)\]\s*TJ""")
        val arrayElementRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)""")

        var pageIndex = 1
        for (block in chunksToScan.distinct()) {
            if (!block.contains("Tj") && !block.contains("TJ")) continue
            val sb = StringBuilder()

            literalStringRegex.findAll(block).forEach { m ->
                val decoded = unescapePdfLiteral(m.groupValues[1])
                if (decoded.isNotBlank()) sb.append(decoded).append(' ')
            }
            tjArrayRegex.findAll(block).forEach { arrMatch ->
                val inner = arrMatch.groupValues[1]
                val lineBuf = StringBuilder()
                arrayElementRegex.findAll(inner).forEach { elem ->
                    lineBuf.append(unescapePdfLiteral(elem.groupValues[1]))
                }
                if (lineBuf.isNotBlank()) sb.append(lineBuf).append('\n')
            }

            val cleaned = sb.toString()
                .replace(Regex("""[ \t]{2,}"""), " ")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
            if (cleaned.length >= 12) {
                extractedPages += "[Page ${pageIndex++}]\n$cleaned"
            }
        }

        return extractedPages.distinct().joinToString("\n\n").trim()
    }

    private fun tryInflate(raw: ByteArray): ByteArray? {
        if (raw.size < 4) return null
        val inflater = Inflater()
        return try {
            inflater.setInput(raw)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var guard = 0
            while (!inflater.finished() && guard++ < 512) {
                val count = inflater.inflate(buf)
                if (count == 0) break
                out.write(buf, 0, count)
            }
            val result = out.toByteArray()
            if (result.isEmpty()) null else result
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun unescapePdfLiteral(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            if (ch == '\\' && i + 1 < s.length) {
                val next = s[i + 1]
                when (next) {
                    'n' -> { out.append('\n'); i += 2 }
                    'r' -> { out.append(' '); i += 2 }
                    't' -> { out.append(' '); i += 2 }
                    '\\', '(', ')' -> { out.append(next); i += 2 }
                    else -> { out.append(next); i += 2 }
                }
            } else {
                if (ch.code in 32..126 || ch == '\n') out.append(ch)
                i++
            }
        }
        return out.toString()
    }

    private fun hasPdfMagicBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 5) return false
        return bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[4] == '-'.code.toByte()
    }

    private fun looksLikeUtf8Text(bytes: ByteArray): Boolean {
        val sampleSize = minOf(bytes.size, 2048)
        var nonText = 0
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return false
            if (b < 0x09 || (b in 0x0E..0x1F && b != 0x1B)) nonText++
        }
        return nonText * 20 < sampleSize
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                error("SOP file exceeds 5 MB safety limit.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: uri.lastPathSegment
    }
}
