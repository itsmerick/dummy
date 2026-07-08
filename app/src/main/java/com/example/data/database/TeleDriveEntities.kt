package com.example.data.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val telegramChatId: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "files",
    indices = [
        Index(value = ["parentFolderId"]),
        Index(value = ["parentFolderId", "uploadDate"])
    ]
)
data class FileEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val size: Long,
    val mimeType: String,
    val parentFolderId: Int, // 0 for main root / Saved Messages
    val status: String, // PENDING, UPLOADING, COMPLETED, FAILED, DOWNLOADING
    val progress: Float = 0f,
    val speed: String = "",
    val uploadDate: Long = System.currentTimeMillis(),
    val telegramMessageIds: String? = null, // JSON list or comma-separated message/document IDs for the chunks
    val localPath: String? = null, // Temporary or cached local path
    val thumbnailUri: String? = null // Generated base64 preview or cached local image preview uri
)

/*
 * Optimized flat metadata projection that acts as our database cache entry.
 * Completely excludes heavy fields like telegramMessageIds and base64 thumbnailUri
 * to ensure folder navigation is fast and has zero GC memory footprint.
 */
data class FileMetadata(
    val id: Int,
    val name: String,
    val size: Long,
    val mimeType: String,
    val parentFolderId: Int,
    val status: String,
    val progress: Float,
    val speed: String,
    val uploadDate: Long,
    val localPath: String? = null
)

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val botToken: String = "",
    val chatName: String = "Saved Messages",
    val mainChatId: String = "",
    val apiId: String = "",
    val apiHash: String = "",
    val phoneNumber: String = "",
    val sessionKey: String = "",
    val isSimulationMode: Boolean = false // Forced MTProto flow by default
)
