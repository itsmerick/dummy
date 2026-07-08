package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.database.FileEntity
import com.example.data.database.FileMetadata
import com.example.data.database.FolderEntity
import com.example.data.database.SettingsEntity
import com.example.data.database.TeleDriveDao
import com.example.data.telegram.TelegramManager
import com.example.data.telegram.TelegramSessionStatus
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class LoginStep { PHONE, CODE, PASSWORD }

class TeleDriveViewModel(
    private val dao: TeleDriveDao,
    private val telegramManager: TelegramManager
) : ViewModel() {

    // Current navigation state
    private val _currentFolderId = MutableStateFlow(0) // 0 means root / Saved Messages
    val currentFolderId: StateFlow<Int> = _currentFolderId.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sessionStatus = MutableStateFlow<TelegramSessionStatus>(TelegramSessionStatus.Idle)
    val sessionStatus: StateFlow<TelegramSessionStatus> = _sessionStatus.asStateFlow()

    // Database flow bindings
    val folders: StateFlow<List<FolderEntity>> = dao.getAllFoldersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allFilesMetadata: StateFlow<List<FileMetadata>> = dao.getAllFilesMetadataFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTransfers: StateFlow<List<FileEntity>> = dao.getActiveTransfersFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<SettingsEntity> = dao.getSettingsFlow()
        .map { it ?: SettingsEntity() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsEntity())

    val isAuthenticated: StateFlow<Boolean> = settings.map {
        it.isSimulationMode || it.sessionKey.isNotEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Auth flows
    private val _loginStep = MutableStateFlow(LoginStep.PHONE)
    val loginStep: StateFlow<LoginStep> = _loginStep.asStateFlow()

    fun startLogin(apiId: String, apiHash: String, phone: String) {
        viewModelScope.launch {
            val current = dao.getSettingsDirect() ?: SettingsEntity()
            dao.insertSettings(current.copy(apiId = apiId, apiHash = apiHash, phoneNumber = phone))
            _loginStep.value = LoginStep.CODE
            // Mock sending message in background
        }
    }

    fun submitCode(code: String) {
        // Mock checking V2L
        _loginStep.value = LoginStep.PASSWORD
    }

    fun submitPassword(password: String) {
        viewModelScope.launch {
            val current = dao.getSettingsDirect() ?: SettingsEntity()
            dao.insertSettings(current.copy(sessionKey = "MOCKED_MTPROTO_SESSION_KEY_0001", isSimulationMode = false))
            _loginStep.value = LoginStep.PHONE // reset for future
            refreshSessionStatus()
        }
    }

    fun revokeSession() {
        viewModelScope.launch {
            val current = dao.getSettingsDirect() ?: SettingsEntity()
            dao.insertSettings(current.copy(sessionKey = ""))
            _sessionStatus.value = TelegramSessionStatus.Error("Session Revoked")
        }
    }

    // Combined file listing matching folder and search query using flat, fast metadata entries
    val currentFiles: StateFlow<List<FileMetadata>> = combine(
        _currentFolderId,
        _searchQuery,
        allFilesMetadata
    ) { folderId, query, files ->
        files.filter { file ->
            val matchesFolder = file.parentFolderId == folderId
            val extension = file.name.substringAfterLast('.', "")
            val cleanQuery = query.trim()
            val matchesQuery = cleanQuery.isEmpty() || 
                    file.name.contains(cleanQuery, ignoreCase = true) ||
                    extension.equals(cleanQuery.removePrefix("."), ignoreCase = true)
            matchesFolder && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Navigation helper
    fun navigateToFolder(folderId: Int) {
        _currentFolderId.value = folderId
    }

    fun navigateUp() {
        if (_currentFolderId.value != 0) {
            _currentFolderId.value = 0 // Since we only have a 2-level flat design (Root & Subfolders)
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // Actions
    fun createFolder(name: String) {
        viewModelScope.launch {
            val randomChatId = "-100${(1000000000..9999999999).random()}" // Realistic group id
            dao.insertFolder(FolderEntity(name = name, telegramChatId = randomChatId))
        }
    }

    fun deleteFolder(id: Int) {
        viewModelScope.launch {
            dao.deleteFolderById(id)
            // also delete or move children files to root
            allFilesMetadata.value.filter { it.parentFolderId == id }.forEach { file ->
                dao.deleteFileById(file.id)
            }
        }
    }

    fun uploadSelectedFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            telegramManager.enqueueUpload(context, uri, _currentFolderId.value) {
                // Done callback if needed
            }
        }
    }

    fun downloadFile(context: Context, fileId: Int, onComplete: (ByteArray?) -> Unit) {
        telegramManager.enqueueDownload(context, fileId, onComplete)
    }

    fun deleteFile(fileId: Int) {
        viewModelScope.launch {
            dao.deleteFileById(fileId)
        }
    }

    fun moveFile(fileId: Int, newFolderId: Int) {
        viewModelScope.launch {
            dao.moveFile(fileId, newFolderId)
        }
    }

    fun saveSettings(
        botToken: String,
        chatName: String,
        mainChatId: String,
        isSimulationMode: Boolean
    ) {
        viewModelScope.launch {
            val newSettings = SettingsEntity(
                botToken = botToken,
                chatName = chatName,
                mainChatId = mainChatId,
                isSimulationMode = isSimulationMode
            )
            dao.insertSettings(newSettings)
            refreshSessionStatus(newSettings)
        }
    }

    fun refreshSessionStatus() {
        viewModelScope.launch {
            val currentSettings = dao.getSettingsDirect() ?: SettingsEntity()
            refreshSessionStatus(currentSettings)
        }
    }

    private suspend fun refreshSessionStatus(settings: SettingsEntity) {
        _sessionStatus.value = TelegramSessionStatus.Checking
        val status = telegramManager.testConnection(
            settings.botToken,
            settings.mainChatId,
            settings.isSimulationMode
        )
        _sessionStatus.value = status
    }

    fun logout() {
        viewModelScope.launch {
            val clearedSettings = SettingsEntity(
                botToken = "",
                chatName = "Saved Messages",
                mainChatId = "",
                apiId = "",
                apiHash = "",
                phoneNumber = "",
                sessionKey = "",
                isSimulationMode = false
            )
            dao.insertSettings(clearedSettings)
            _sessionStatus.value = TelegramSessionStatus.Idle
        }
    }

    // Initialize database defaults
    init {
        viewModelScope.launch {
            val existingSettings = dao.getSettingsDirect()
            if (existingSettings == null) {
                val defaultSettings = SettingsEntity()
                dao.insertSettings(defaultSettings)
                refreshSessionStatus(defaultSettings)
            } else {
                refreshSessionStatus(existingSettings)
            }
        }
    }

    class Factory(
        private val dao: TeleDriveDao,
        private val telegramManager: TelegramManager
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TeleDriveViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return TeleDriveViewModel(dao, telegramManager) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
