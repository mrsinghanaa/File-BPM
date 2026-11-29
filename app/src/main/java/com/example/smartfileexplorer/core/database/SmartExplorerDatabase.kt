package com.example.smartfileexplorer.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.smartfileexplorer.core.database.dao.BpmAnalysisDao
import com.example.smartfileexplorer.core.database.dao.MusicTrackDao
import com.example.smartfileexplorer.core.database.dao.PlaylistDao
import com.example.smartfileexplorer.core.database.entity.BpmAnalysisEntity
import com.example.smartfileexplorer.core.database.entity.MusicTrackEntity
import com.example.smartfileexplorer.core.database.entity.PlaylistEntity
import com.example.smartfileexplorer.core.database.entity.PlaylistTrackEntity

@Database(
    entities = [
        MusicTrackEntity::class,
        BpmAnalysisEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SmartExplorerDatabase : RoomDatabase() {
    abstract fun musicTrackDao(): MusicTrackDao
    abstract fun bpmAnalysisDao(): BpmAnalysisDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
        const val DATABASE_NAME = "smart_file_explorer.db"

        // Scaffolded migration path for future schema upgrades without destructive data loss
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Future schema migration placeholder
            }
        }

        @Volatile
        private var instance: SmartExplorerDatabase? = null

        fun getInstance(context: Context): SmartExplorerDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SmartExplorerDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
