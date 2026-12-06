package com.example.apexscan.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        DocumentPageEntity::class,
        OcrResultEntity::class,
        OcrResultFtsEntity::class,
        SignatureEntity::class,
        AnnotationEntity::class,
        TagEntity::class,
        DocumentTagCrossRef::class,
        ExportHistoryEntity::class,
        ScanSessionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ApexDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun documentPageDao(): DocumentPageDao
    abstract fun folderDao(): FolderDao
    abstract fun ocrResultDao(): OcrResultDao
    abstract fun signatureDao(): SignatureDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun tagDao(): TagDao
    abstract fun exportHistoryDao(): ExportHistoryDao
    abstract fun scanSessionDao(): ScanSessionDao

    companion object {
        const val DATABASE_NAME = "apexscan_local.db"

        /**
         * Example forward migration template preserved for future schema releases.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE documents ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
            }
        }

        fun build(context: Context): ApexDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                ApexDatabase::class.java,
                DATABASE_NAME
            ).build()
        }
    }
}
