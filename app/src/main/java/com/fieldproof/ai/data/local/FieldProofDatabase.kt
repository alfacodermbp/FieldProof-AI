package com.fieldproof.ai.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fieldproof.ai.data.local.dao.*
import com.fieldproof.ai.data.local.entity.*

@Database(
    entities = [
        ManifestEntity::class,
        InventoryItemEntity::class,
        InspectionEntity::class,
        ScanObservationEntity::class,
        EvidenceMetadataEntity::class,
        DiscrepancyEntity::class,
        SopDocumentEntity::class,
        SopChunkEntity::class,
        SopChunkFtsEntity::class,
        AgentActionLogEntity::class,
        ReportEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class FieldProofDatabase : RoomDatabase() {
    abstract fun manifestDao(): ManifestDao
    abstract fun inspectionDao(): InspectionDao
    abstract fun scanObservationDao(): ScanObservationDao
    abstract fun discrepancyDao(): DiscrepancyDao
    abstract fun sopDao(): SopDao
    abstract fun agentActionDao(): AgentActionDao
    abstract fun reportDao(): ReportDao

    companion object {
        const val DATABASE_NAME = "fieldproof_ai.db"

        /**
         * Explicit schema migration from initial schema v1 to v2 adding
         * batch/expiry tracking, quality diagnostics, and audit metadata.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE inventory_items ADD COLUMN batch_number TEXT")
                db.execSQL("ALTER TABLE inventory_items ADD COLUMN expiry_date TEXT")
                db.execSQL("ALTER TABLE inventory_items ADD COLUMN suspected_damage INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE inventory_items ADD COLUMN human_confirmed INTEGER NOT NULL DEFAULT 0")

                db.execSQL("ALTER TABLE scan_observations ADD COLUMN extracted_batch TEXT")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN extracted_expiry TEXT")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN quality_issues_csv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN blur_score REAL")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN brightness_score REAL")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN is_duplicate_scan INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN requires_manual_confirmation INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN suspected_damage INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN barcode_latency_ms INTEGER")
                db.execSQL("ALTER TABLE scan_observations ADD COLUMN ocr_latency_ms INTEGER")

                db.execSQL("ALTER TABLE discrepancies ADD COLUMN expected_value TEXT")
                db.execSQL("ALTER TABLE discrepancies ADD COLUMN observed_value TEXT")
                db.execSQL("ALTER TABLE discrepancies ADD COLUMN reason TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE discrepancies ADD COLUMN confirmation_status TEXT NOT NULL DEFAULT 'PENDING'")

                db.execSQL("ALTER TABLE sop_documents ADD COLUMN version TEXT NOT NULL DEFAULT '1.0'")
                db.execSQL("ALTER TABLE sop_documents ADD COLUMN source_type TEXT NOT NULL DEFAULT 'TEXT'")
            }
        }

        @Volatile
        private var INSTANCE: FieldProofDatabase? = null

        fun getInstance(context: Context): FieldProofDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FieldProofDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
