/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: AppDatabase.kt
 * Purpose: Configures the Room database and provides enum type converters for priority, status, and sync state.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.local

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import android.content.Context

/**
 * Converts [IssuePriority], [IssueStatus], and [SyncState] enums to and from their string names
 * for stable Room storage.
 */
object EnumConverters {

    @TypeConverter
    fun priorityToString(priority: IssuePriority?): String? = priority?.name

    @TypeConverter
    fun priorityFromString(value: String?): IssuePriority? =
        value?.let { IssuePriority.valueOf(it) }

    @TypeConverter
    fun statusToString(status: IssueStatus?): String? = status?.name

    @TypeConverter
    fun statusFromString(value: String?): IssueStatus? =
        value?.let { IssueStatus.valueOf(it) }

    @TypeConverter
    fun syncStateToString(syncState: SyncState?): String? = syncState?.name

    @TypeConverter
    fun syncStateFromString(value: String?): SyncState? =
        value?.let { SyncState.valueOf(it) }
}

/**
 * The Room database for the Bug Tracker app.
 *
 * Database name: bug_tracker_database. Version: 1. Schema export is disabled.
 */
@Database(
    entities = [IssueEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun issueDao(): IssueDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "bug_tracker_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
