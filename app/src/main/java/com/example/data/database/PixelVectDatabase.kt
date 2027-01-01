package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProjectEntity::class,
        RecentColorEntity::class,
        CustomBrushEntity::class,
        CustomPatternEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class PixelVectDatabase : RoomDatabase() {
    abstract fun dao(): PixelVectDao

    companion object {
        @Volatile
        private var INSTANCE: PixelVectDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_brushes` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `tipType` TEXT NOT NULL,
                        `brushMode` TEXT NOT NULL,
                        `motif` TEXT NOT NULL,
                        `stampImagePath` TEXT,
                        `spacingPx` REAL NOT NULL,
                        `scatterJitterPx` REAL NOT NULL,
                        `scaleJitter` REAL NOT NULL,
                        `baseRotationDeg` REAL NOT NULL,
                        `angleJitterDeg` REAL NOT NULL,
                        `followTangent` INTEGER NOT NULL,
                        `taperStart` REAL NOT NULL,
                        `taperEnd` REAL NOT NULL,
                        `tintWithStrokeColor` INTEGER NOT NULL,
                        `opacity` REAL NOT NULL,
                        `strokeWidth` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `custom_patterns` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `layout` TEXT NOT NULL,
                        `tileWidth` REAL NOT NULL,
                        `tileHeight` REAL NOT NULL,
                        `spacingX` REAL NOT NULL,
                        `spacingY` REAL NOT NULL,
                        `scale` REAL NOT NULL,
                        `rotationDeg` REAL NOT NULL,
                        `backgroundColor` INTEGER NOT NULL,
                        `opacity` REAL NOT NULL,
                        `tileLayersJson` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `custom_brushes` ADD COLUMN `pressureSizeSensitivity` REAL NOT NULL DEFAULT 0.65")
                db.execSQL("ALTER TABLE `custom_brushes` ADD COLUMN `pressureOpacitySensitivity` REAL NOT NULL DEFAULT 0.0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_projects_modifiedAt` ON `projects` (`modifiedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recent_colors_lastUsed` ON `recent_colors` (`lastUsed`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_brushes_createdAt` ON `custom_brushes` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_custom_patterns_createdAt` ON `custom_patterns` (`createdAt`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `custom_brushes` ADD COLUMN `strokeSmoothing` REAL NOT NULL DEFAULT 0.55")
            }
        }

        fun getDatabase(context: Context): PixelVectDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    PixelVectDatabase::class.java,
                    "pixelvect_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration(false)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
