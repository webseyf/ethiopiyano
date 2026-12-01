package com.ethiopiyano.research.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter
    fun fromResearchSection(value: ResearchSection): String = value.name

    @TypeConverter
    fun toResearchSection(value: String): ResearchSection =
        runCatching { ResearchSection.valueOf(value) }.getOrDefault(ResearchSection.CHRISTIAN)

    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus =
        runCatching { SyncStatus.valueOf(value) }.getOrDefault(SyncStatus.PENDING_UPLOAD)
}

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        TagEntity::class,
        DocumentTagCrossRef::class,
        AttachmentEntity::class,
        SyncMetadataEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class EthiopiyanoDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun documentDao(): DocumentDao
    abstract fun tagDao(): TagDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun syncMetadataDao(): SyncMetadataDao

    companion object {
        fun build(context: Context): EthiopiyanoDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                EthiopiyanoDatabase::class.java,
                "ethiopiyano_research.db"
            ).fallbackToDestructiveMigration().build()
        }
    }
}
