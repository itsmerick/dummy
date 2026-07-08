package com.example.data.telegram

sealed class TelegramSessionStatus {
    object Idle : TelegramSessionStatus()
    object Checking : TelegramSessionStatus()
    data class Connected(val botName: String, val botUsername: String, val chatId: String) : TelegramSessionStatus()
    data class Error(val message: String) : TelegramSessionStatus()
    object SimulationMode : TelegramSessionStatus()
}
