package com.example.data.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TeleDriveDao {
    // Folders
    @Query("SELECT * FROM folders ORDER BY createdAt DESC")
    fun getAllFoldersFlow(): Flow<List<FolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteFolderById(id: Int)

    // Files
    @Query("SELECT * FROM files WHERE parentFolderId = :folderId ORDER BY uploadDate DESC")
    fun getFilesByFolderFlow(folderId: Int): Flow<List<FileEntity>>

    @Query("SELECT id, name, size, mimeType, parentFolderId, status, progress, speed, uploadDate, localPath FROM files WHERE parentFolderId = :folderId ORDER BY uploadDate DESC")
    fun getFilesMetadataByFolderFlow(folderId: Int): Flow<List<FileMetadata>>

    @Query("SELECT id, name, size, mimeType, parentFolderId, status, progress, speed, uploadDate, localPath FROM files ORDER BY uploadDate DESC")
    fun getAllFilesMetadataFlow(): Flow<List<FileMetadata>>

    @Query("SELECT * FROM files ORDER BY uploadDate DESC")
    fun getAllFilesFlow(): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE status IN ('PENDING', 'UPLOADING', 'DOWNLOADING')")
    fun getActiveTransfersFlow(): Flow<List<FileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFile(file: FileEntity): Long

    @Update
    suspend fun updateFile(file: FileEntity)

    @Query("DELETE FROM files WHERE id = :id")
    suspend fun deleteFileById(id: Int)

    @Query("UPDATE files SET parentFolderId = :newFolderId WHERE id = :fileId")
    suspend fun moveFile(fileId: Int, newFolderId: Int)

    @Query("SELECT * FROM files WHERE id = :id")
    suspend fun getFileById(id: Int): FileEntity?

    // Settings
    @Query("SELECT * FROM settings WHERE id = 1")
    fun getSettingsFlow(): Flow<SettingsEntity?>

    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun getSettingsDirect(): SettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettings(settings: SettingsEntity)
}
