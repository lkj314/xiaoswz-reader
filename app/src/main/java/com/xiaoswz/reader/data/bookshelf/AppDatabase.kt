package com.xiaoswz.reader.data.bookshelf

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [BookEntity::class], version = 2, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao

    companion object {
        /**
         * v1 → v2（0.16.0）：新增 status（阅读状态）与 progress_percent（进度百分比）两列。
         *
         * 0.20.8 起**移除 fallbackToDestructiveMigration**：以前任何未写迁移的 schema 变更都会
         * 静默清空用户书架（团队只能靠「这张表不进 Room」绕开，见 ChapterCacheManager/BookMetaCache 注释）。
         * 现在改为「缺迁移就抛 IllegalStateException」——宁可崩溃让人发现，也不悄悄删数据。
         * 今后每次改 BookEntity，必须同步：version+1、写 Migration、更新 schemas/ 下的 JSON。
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookshelf ADD COLUMN status TEXT NOT NULL DEFAULT 'reading'")
                db.execSQL("ALTER TABLE bookshelf ADD COLUMN progress_percent INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bookshelf.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
