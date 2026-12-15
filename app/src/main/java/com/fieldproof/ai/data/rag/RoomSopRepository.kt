package com.fieldproof.ai.data.rag

import android.content.Context
import android.net.Uri
import com.fieldproof.ai.data.local.FieldProofDatabase
import com.fieldproof.ai.data.local.PrivateEvidenceStorage
import com.fieldproof.ai.data.local.SampleDatasetProvider
import com.fieldproof.ai.data.local.entity.SopChunkEntity
import com.fieldproof.ai.data.local.entity.SopDocumentEntity
import com.fieldproof.ai.domain.model.SopDocument
import com.fieldproof.ai.domain.model.SopReference
import com.fieldproof.ai.domain.model.SopSection
import com.fieldproof.ai.domain.repository.SopRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * Offline SOP retrieval-augmented generation layer backed by Room + SQLite FTS4
 * with deterministic lexical ranking fallback and version tracking.
 */
class RoomSopRepository(
    private val context: Context,
    private val db: FieldProofDatabase,
    private val storage: PrivateEvidenceStorage,
    private val parser: SopDocumentParser = SopDocumentParser(context)
) : SopRepository {

    private val sopDao = db.sopDao()

    override fun getAllDocuments(): Flow<List<SopDocument>> =
        sopDao.observeAllDocuments().map { docs ->
            docs.map { doc ->
                val chunks = sopDao.getChunksForDocument(doc.id).map { it.toDomain() }
                doc.toDomain(chunks)
            }
        }

    override suspend fun importDocument(uri: Uri): Result<SopDocument> = withContext(Dispatchers.IO) {
        val parsed = parser.parseUri(uri).getOrElse { return@withContext Result.failure(it) }
        importTextDocument(parsed.title, parsed.bodyText, parsed.sourceType)
    }

    override suspend fun importTextDocument(
        title: String,
        body: String,
        sourceType: String
    ): Result<SopDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTitle = title.trim().ifBlank { "Untitled SOP" }
            val existingDocs = sopDao.observeAllDocuments().first()
            val priorVersion = existingDocs
                .filter { it.title.equals(cleanTitle, ignoreCase = true) }
                .maxByOrNull { it.importedAtEpochMs }
                ?.version
            val nextVersion = bumpVersion(priorVersion)

            val docId = "sop-${UUID.randomUUID().toString().take(12)}"
            val localFile = File(storage.sopsRoot, "$docId.txt")
            localFile.writeText(body, Charsets.UTF_8)

            val sections = SopChunker.chunkDocument(docId, body)
            if (sections.isEmpty()) error("Document contains no indexable sections.")

            val now = Instant.now()
            val docEntity = SopDocumentEntity(
                id = docId,
                title = cleanTitle,
                uri = localFile.toURI().toString(),
                importedAtEpochMs = now.toEpochMilli(),
                version = nextVersion,
                sourceType = sourceType
            )
            val chunkEntities = sections.map {
                SopChunkEntity(
                    documentId = docId,
                    sectionTitle = it.sectionTitle,
                    body = it.body,
                    pageNumber = it.pageNumber,
                    chunkIndex = it.chunkIndex
                )
            }
            sopDao.insertDocumentWithChunks(docEntity, chunkEntities)
            docEntity.toDomain(sections)
        }
    }

    override suspend fun loadSampleSop(): SopDocument = withContext(Dispatchers.IO) {
        val existing = sopDao.getDocumentOnce(SampleDatasetProvider.SAMPLE_SOP_ID)
        if (existing != null) {
            val chunks = sopDao.getChunksForDocument(existing.id).map { it.toDomain() }
            return@withContext existing.toDomain(chunks)
        }
        val docId = SampleDatasetProvider.SAMPLE_SOP_ID
        val localFile = File(storage.sopsRoot, "$docId.txt")
        localFile.writeText(SampleDatasetProvider.SAMPLE_SOP_BODY, Charsets.UTF_8)

        val sections = SopChunker.chunkDocument(docId, SampleDatasetProvider.SAMPLE_SOP_BODY)
        val docEntity = SopDocumentEntity(
            id = docId,
            title = SampleDatasetProvider.SAMPLE_SOP_TITLE,
            uri = localFile.toURI().toString(),
            importedAtEpochMs = Instant.now().toEpochMilli(),
            version = "1.0-sample",
            sourceType = "SAMPLE"
        )
        val chunkEntities = sections.map {
            SopChunkEntity(
                documentId = docId,
                sectionTitle = it.sectionTitle,
                body = it.body,
                pageNumber = it.pageNumber,
                chunkIndex = it.chunkIndex
            )
        }
        sopDao.insertDocumentWithChunks(docEntity, chunkEntities)
        docEntity.toDomain(sections)
    }

    override suspend fun search(query: String): List<SopSection> = withContext(Dispatchers.IO) {
        val tokens = SopChunker.tokenizeQuery(query)
        val ftsQuery = SopChunker.buildFtsMatchQuery(query)
        if (ftsQuery != null) {
            val ftsHits = runCatching { sopDao.searchChunksFts(ftsQuery, 24) }.getOrNull().orEmpty()
            if (ftsHits.isNotEmpty()) {
                return@withContext ftsHits
                    .map { it.toDomain() }
                    .sortedByDescending { SopChunker.lexicalScore(it.sectionTitle, it.body, tokens) }
            }
        }
        val all = sopDao.getAllChunksOnce().map { it.toDomain() }
        if (tokens.isEmpty()) return@withContext all.take(10)
        all.map { it to SopChunker.lexicalScore(it.sectionTitle, it.body, tokens) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(15)
    }

    override suspend fun searchWithReferences(query: String, limit: Int): List<SopReference> =
        withContext(Dispatchers.IO) {
            val sections = search(query).take(limit)
            if (sections.isEmpty()) return@withContext emptyList()
            val docsById = sopDao.observeAllDocuments().first().associateBy { it.id }
            sections.mapNotNull { sec ->
                val doc = docsById[sec.documentId] ?: return@mapNotNull null
                val pageSuffix = sec.pageNumber?.let { " (p.$it)" } ?: ""
                SopReference(
                    documentId = doc.id,
                    documentTitle = "${doc.title} v${doc.version}$pageSuffix",
                    sectionTitle = sec.sectionTitle,
                    snippet = sec.body.take(260)
                )
            }
        }

    override suspend fun deleteDocument(id: String) = withContext(Dispatchers.IO) {
        val existing = sopDao.getDocumentOnce(id)
        sopDao.deleteDocument(id)
        existing?.uri?.let { uriStr ->
            runCatching {
                val f = File(URI_parse(uriStr))
                if (f.exists() && f.canonicalPath.startsWith(storage.sopsRoot.canonicalPath + File.separator)) {
                    f.delete()
                }
            }
        }
        Unit
    }

    private fun URI_parse(uri: String): java.net.URI = java.net.URI(uri)

    private fun bumpVersion(prior: String?): String {
        if (prior == null) return "1.0"
        val clean = prior.substringBefore('-')
        val parts = clean.split('.')
        val major = parts.getOrNull(0)?.toIntOrNull() ?: 1
        val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return "$major.${minor + 1}"
    }

    private fun SopDocumentEntity.toDomain(sections: List<SopSection>) = SopDocument(
        id = id,
        title = title,
        uri = uri,
        sections = sections,
        importedAt = Instant.ofEpochMilli(importedAtEpochMs),
        version = version,
        sourceType = sourceType
    )

    private fun SopChunkEntity.toDomain() = SopSection(
        documentId = documentId,
        sectionTitle = sectionTitle,
        body = body,
        pageNumber = pageNumber,
        chunkIndex = chunkIndex
    )
}
