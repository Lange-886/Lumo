package io.github.cinevault.player.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaSourceEntity::class,
        MediaItemEntity::class,
        MediaFileEntity::class,
        PlaybackProgressEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class CineVaultDatabase : RoomDatabase() {
    abstract fun sourceDao(): MediaSourceDao
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun mediaFileDao(): MediaFileDao
    abstract fun progressDao(): PlaybackProgressDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN releaseDate TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN region TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN totalEpisodes INTEGER")
            }
        }

        @Volatile
        private var INSTANCE: CineVaultDatabase? = null

        fun getInstance(context: Context): CineVaultDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CineVaultDatabase::class.java,
                    "cinevault_library.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
