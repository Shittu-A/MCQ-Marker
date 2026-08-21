package com.mcqmarker.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v1 -> v2 adds the customizable id spec and header write-in fields. Done as a real migration
 * (not a destructive fallback) so tests and results created before the upgrade survive it.
 * Existing rows get an empty idSpec, which [TestEntity.toConfig] reads as "use the legacy
 * numeric idDigits", and the default "Name" header field.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tests ADD COLUMN idSpec TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE tests ADD COLUMN headerFieldsCsv TEXT NOT NULL DEFAULT 'Name'")
    }
}

@Database(
    entities = [TestEntity::class, ResultEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun testDao(): TestDao
    abstract fun resultDao(): ResultDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mcq_marker.db"
                ).addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration()   // last resort only; MIGRATION_1_2 is preferred
                    .build().also { INSTANCE = it }
            }
    }
}
