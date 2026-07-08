package com.example

import android.app.Application
import com.example.data.database.TeleDriveDatabase
import com.example.data.telegram.TelegramManager

class TeleDriveApplication : Application() {
    
    val database: TeleDriveDatabase by lazy {
        TeleDriveDatabase.getDatabase(this)
    }

    val dao by lazy {
        database.teleDriveDao()
    }

    val telegramManager by lazy {
        TelegramManager(dao)
    }
}
