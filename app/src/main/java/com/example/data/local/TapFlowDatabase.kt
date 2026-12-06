package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ManualStepEntity::class],
    version = 3,
    exportSchema = false
)
abstract class TapFlowDatabase : RoomDatabase() {
    abstract fun tapFlowDao(): TapFlowDao

    companion object {
        @Volatile
        private var INSTANCE: TapFlowDatabase? = null

        fun getInstance(context: Context): TapFlowDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    TapFlowDatabase::class.java,
                    "tapflow_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
