package com.example.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [FolderEntity::class, FileEntity::class, SettingsEntity::class],
    version = 2,
    exportSchema = false
)
abstract class TeleDriveDatabase : RoomDatabase() {
    abstract fun teleDriveDao(): TeleDriveDao

    companion object {
        @Volatile
        private var INSTANCE: TeleDriveDatabase? = null

        fun getDatabase(context: Context): TeleDriveDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    TeleDriveDatabase::class.java,
                    "teledrive_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
