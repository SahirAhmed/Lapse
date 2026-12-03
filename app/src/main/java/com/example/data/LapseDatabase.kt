package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CollectionEntity::class, PhotoEntryEntity::class],
    version = 3,
    exportSchema = false
)
abstract class LapseDatabase : RoomDatabase() {
    abstract fun lapseDao(): LapseDao

    companion object {
        @Volatile
        private var instance: LapseDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photo_entries ADD COLUMN offsetXFraction REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE photo_entries ADD COLUMN offsetYFraction REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE photo_entries ADD COLUMN scale REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE photo_entries ADD COLUMN isAligned INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE collections ADD COLUMN focusSubject TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): LapseDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    LapseDatabase::class.java,
                    "lapse_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
