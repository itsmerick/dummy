package com.example.data.telegram

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.example.data.database.FileEntity
import com.example.data.database.SettingsEntity
import com.example.data.database.TeleDriveDao
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class TelegramManager(private val dao: TeleDriveDao) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /*
     * Resolves metadata for an Android Uri (name, size, mimeType).
     */
    fun getUriMetadata(context: Context, uri: Uri): Triple<String, Long, String> {
        var name = "unnamed_file"
        var size = 0L
        val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"

        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIndex != -1) name = cursor.getString(nameIndex)
                if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
            }
        }
        return Triple(name, size, mimeType)
    }

    /*
     * Entry point to upload a file. Handled asynchronously to keep UI fast.
     */
    fun enqueueUpload(context: Context, uri: Uri, parentFolderId: Int, onComplete: () -> Unit) {
        scope.launch {
            val (name, size, mimeType) = getUriMetadata(context, uri)
            
            // Create pending file entity
            val fileId = dao.insertFile(
                FileEntity(
                    name = name,
                    size = size,
                    mimeType = mimeType,
                    parentFolderId = parentFolderId,
                    status = "PENDING",
                    progress = 0f,
                    speed = "Connecting..."
                )
            ).toInt()

            val settings = dao.getSettingsDirect() ?: SettingsEntity()

            try {
                if (settings.isSimulationMode) {
                    runSimulatedUpload(fileId, name, size)
                } else {
                    runRealUpload(context, fileId, uri, name, size, mimeType, settings)
                }
            } catch (e: Exception) {
                Log.e("TelegramManager", "Upload failed", e)
                dao.getFileById(fileId)?.let { file ->
                    dao.updateFile(file.copy(status = "GAGAL", speed = "Error: ${e.localizedMessage}"))
                }
            } finally {
                withContext(Dispatchers.Main) {
                    onComplete()
                }
            }
        }
    }

    /*
     * Verifies the Telegram API connection and checks bot credentials.
     */
    suspend fun testConnection(botToken: String, chatId: String, isSimulationMode: Boolean): TelegramSessionStatus = withContext(Dispatchers.IO) {
        if (isSimulationMode) {
            return@withContext TelegramSessionStatus.SimulationMode
        }
        if (botToken.isEmpty()) {
            return@withContext TelegramSessionStatus.Error("Bot Token is not configured.")
        }
        try {
            val url = "https://api.telegram.org/bot$botToken/getMe"
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext TelegramSessionStatus.Error("API response error: Code ${response.code}")
                }
                val bodyStr = response.body?.string() ?: return@withContext TelegramSessionStatus.Error("Empty API response.")
                val json = JSONObject(bodyStr)
                if (json.optBoolean("ok", false)) {
                    val result = json.optJSONObject("result")
                    val firstName = result?.optString("first_name") ?: "Bot"
                    val username = result?.optString("username") ?: "unknown_bot"
                    
                    return@withContext TelegramSessionStatus.Connected(
                        botName = firstName,
                        botUsername = username,
                        chatId = chatId.ifEmpty { "Default (@me / Saved Messages)" }
                    )
                } else {
                    val description = json.optString("description", "Unauthorized or invalid bot token.")
                    return@withContext TelegramSessionStatus.Error("Telegram Error: $description")
                }
            }
        } catch (e: Exception) {
            Log.e("TelegramManager", "Connection test failed", e)
            return@withContext TelegramSessionStatus.Error("Network Error: ${e.localizedMessage ?: "Unknown error"}")
        }
    }

    /*
     * Simulates an ultra-fast aria2c-style parallel streaming upload.
     */
    /*
     * Simulates an ultra-fast aria2c-style parallel streaming upload using the C++ native engine.
     */
    private suspend fun runSimulatedUpload(fileId: Int, name: String, size: Long) {
        val file = dao.getFileById(fileId) ?: return
        dao.updateFile(file.copy(status = "MENGUNGGAH", progress = 0.05f, speed = "Orchestrating C++ native threadpool..."))

        val nativeEngine = NativeUploaderEngine()
        val sessionId = nativeEngine.initSession(size, name, maxConnections = 8, minSplitSize = 5 * 1024 * 1024)

        try {
            coroutineScope {
                // Poll status from the native engine and persist to Room DB
                val pollerJob = launch {
                    val floatBuffer = java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder())
                    val outStrings = Array(3) { "" } // [status, speed, telegramFileIds]
                    
                    while (isActive) {
                        val res = nativeEngine.getSessionStatusBuffer(sessionId, floatBuffer, outStrings)
                        if (res == 0) {
                            val status = outStrings[0]
                            val speed = outStrings[1]
                            val progress = floatBuffer.getFloat(0)

                            dao.getFileById(fileId)?.let { currentFile ->
                                dao.updateFile(
                                    currentFile.copy(
                                        status = status,
                                        progress = progress,
                                        speed = speed
                                    )
                                )
                            }
                            if (status == "SELESAI" || status == "GAGAL") {
                                break
                            }
                        }
                        delay(250)
                    }
                }

                // Jalankan 8 pekerja simulator unggahan segmen konkuren
                val workers = (0 until 8).map { workerId ->
                    async {
                        val jobBuffer = java.nio.ByteBuffer.allocateDirect(40).order(java.nio.ByteOrder.nativeOrder())
                        while (isActive) {
                            val hasSegment = nativeEngine.getSegmentToUploadBuffer(sessionId, jobBuffer)
                            if (!hasSegment) break
                            
                            val jobSegmentId = jobBuffer.getLong(0).toInt()
                            val jobLength = jobBuffer.getLong(16)

                            val steps = Random.nextInt(15, 30)
                            for (step in 1..steps) {
                                delay(Random.nextLong(100, 300))
                                val uploaded = (jobLength * step) / steps
                                nativeEngine.updateSegmentProgress(sessionId, jobSegmentId, uploaded)
                            }
                            nativeEngine.finishSegment(sessionId, jobSegmentId, true, "sim_msg_${Random.nextInt(10000, 99999)}")
                        }
                    }
                }

                workers.awaitAll()
                pollerJob.cancelAndJoin()
            }
        } finally {
            // Pastikan dealokasi memori native C++ dilakukan dengan benar
            nativeEngine.freeSession(sessionId)
        }

        // Pastikan status akhir disimpan dengan benar
        dao.getFileById(fileId)?.let { currentFile ->
            dao.updateFile(
                currentFile.copy(
                    status = "SELESAI",
                    progress = 1.0f,
                    speed = "Success"
                )
            )
        }
    }

    /*
     * Executes a real parallel chunked upload to the actual Telegram Bot API,
     * fully orchestrated by the C++ native segment-based streaming uploader
     * with zero-copy direct ByteBuffers and flat JNI allocations.
     */
    private suspend fun runRealUpload(
        context: Context,
        fileId: Int,
        uri: Uri,
        name: String,
        size: Long,
        mimeType: String,
        settings: SettingsEntity
    ) {
        val botToken = settings.botToken
        val chatId = settings.mainChatId.ifEmpty { "@me" }

        if (botToken.isEmpty()) {
            throw IllegalArgumentException("Telegram Bot Token is empty. Please configure it in settings.")
        }

        // Direct ByteBuffer read to completely avoid JVM heap allocations for files
        val directBuffer = withContext(Dispatchers.IO) {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                java.io.FileInputStream(pfd.fileDescriptor).channel.use { channel ->
                    val buffer = java.nio.ByteBuffer.allocateDirect(size.toInt())
                    var totalRead = 0
                    while (totalRead < size) {
                        val read = channel.read(buffer)
                        if (read == -1) break
                        totalRead += read
                    }
                    buffer.flip()
                    buffer
                }
            } ?: throw IllegalArgumentException("Could not read file data")
        }

        dao.getFileById(fileId)?.let { 
            dao.updateFile(it.copy(status = "MENGUNGGAH", progress = 0.05f, speed = "Spawning C++ segment workers...")) 
        }

        val nativeEngine = NativeUploaderEngine()
        // Max parallel connections of 3 to avoid Telegram rate limiting, 5MB chunks (same as before)
        val sessionId = nativeEngine.initSession(size, name, maxConnections = 3, minSplitSize = 5 * 1024 * 1024)

        try {
            coroutineScope {
                // Ambil polling status progres dari core C++ JNI menggunakan passing parameter datar (DirectByteBuffer)
                val pollerJob = launch {
                    val floatBuffer = java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder())
                    val outStrings = Array(3) { "" } // [status, speed, telegramFileIds]
                    
                    while (isActive) {
                        val res = nativeEngine.getSessionStatusBuffer(sessionId, floatBuffer, outStrings)
                        if (res == 0) {
                            val status = outStrings[0]
                            val speed = outStrings[1]
                            val progress = floatBuffer.getFloat(0)

                            dao.getFileById(fileId)?.let { currentFile ->
                                dao.updateFile(
                                    currentFile.copy(
                                        status = status,
                                        progress = progress,
                                        speed = speed
                                    )
                                )
                            }
                            if (status == "SELESAI" || status == "GAGAL") {
                                break
                            }
                        }
                        delay(250)
                    }
                }

                // 3 Pekerja Jaringan Konkuren mengambil muatan segmen dari antrean C++ menggunakan array datar
                val workers = (0 until 3).map { workerId ->
                    async {
                        // Pra-alokasi ByteBuffer langsung 40-byte (5 Long * 8 byte) untuk thread pekerja ini mengambil tugas segmen
                        // sepenuhnya menghindari alokasi objek SegmentJob dan array marshalling selama panggilan JNI!
                        val jobBuffer = java.nio.ByteBuffer.allocateDirect(40).order(java.nio.ByteOrder.nativeOrder())

                        while (isActive) {
                            val hasSegment = nativeEngine.getSegmentToUploadBuffer(sessionId, jobBuffer)
                            if (!hasSegment) break

                            val jobSegmentId = jobBuffer.getLong(0).toInt()
                            val jobOffset = jobBuffer.getLong(8)
                            val jobLength = jobBuffer.getLong(16)
                            val jobPartIndex = jobBuffer.getLong(24).toInt()
                            val jobTotalParts = jobBuffer.getLong(32).toInt()
                            
                            try {
                                val startOffset = jobOffset.toInt()
                                val partName = "$name.part_${jobPartIndex}_of_${jobTotalParts}"

                                // Custom OkHttp RequestBody with byte-level streaming feedback from direct ByteBuffer
                                val progressBody = object : okhttp3.RequestBody() {
                                    override fun contentType() = "application/octet-stream".toMediaTypeOrNull()
                                    override fun contentLength() = jobLength
                                    override fun writeTo(sink: okio.BufferedSink) {
                                        val bufferSize = 8192
                                        val tempArray = ByteArray(bufferSize)
                                        val totalLength = jobLength.toInt()
                                        var offset = 0
                                        
                                        // Duplicate the direct ByteBuffer so we can read from it concurrently on multiple threads safely
                                        val threadBuffer = directBuffer.duplicate()
                                        threadBuffer.position(startOffset)

                                        while (offset < totalLength) {
                                            val len = kotlin.math.min(bufferSize, totalLength - offset)
                                            threadBuffer.get(tempArray, 0, len)
                                            sink.write(tempArray, 0, len)
                                            offset += len
                                            nativeEngine.updateSegmentProgress(sessionId, jobSegmentId, offset.toLong())
                                        }
                                    }
                                }

                                val requestBody = MultipartBody.Builder()
                                    .setType(MultipartBody.FORM)
                                    .addFormDataPart("chat_id", chatId)
                                    .addFormDataPart("document", partName, progressBody)
                                    .build()

                                val request = Request.Builder()
                                    .url("https://api.telegram.org/bot$botToken/sendDocument")
                                    .post(requestBody)
                                    .build()

                                client.newCall(request).execute().use { response ->
                                    if (!response.isSuccessful) {
                                        throw Exception("Telegram API chunk failed: ${response.code}")
                                    }
                                    val json = JSONObject(response.body?.string() ?: "{}")
                                    if (!json.getBoolean("ok")) {
                                        throw Exception("Telegram response chunk error: ${json.optString("description")}")
                                    }

                                    val result = json.getJSONObject("result")
                                    val document = result.getJSONObject("document")
                                    val fileIdFromTelegram = document.getString("file_id")

                                    nativeEngine.finishSegment(sessionId, jobSegmentId, true, fileIdFromTelegram)
                                }
                            } catch (e: Exception) {
                                Log.e("TelegramManager", "Worker segment upload failure", e)
                                nativeEngine.finishSegment(sessionId, jobSegmentId, false, null)
                                throw e // Propagate error to cancel sibling workers under coroutineScope
                            }
                        }
                    }
                }

                workers.awaitAll()
                pollerJob.cancelAndJoin()
            }
        } finally {
            // Bebaskan memori alokasi sesi native (mencegah memory leak)
            val floatBuffer = java.nio.ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder())
            val outStrings = Array(3) { "" }
            val res = nativeEngine.getSessionStatusBuffer(sessionId, floatBuffer, outStrings)
            nativeEngine.freeSession(sessionId)

            // Simpan status akhir file yang selesai beserta ID file telegram gabungan
            if (res == 0 && outStrings[0] == "SELESAI") {
                dao.getFileById(fileId)?.let { currentFile ->
                    dao.updateFile(
                        currentFile.copy(
                            status = "SELESAI",
                            progress = 1.0f,
                            speed = "Success",
                            telegramMessageIds = outStrings[2]
                        )
                    )
                }
            }
        }
    }

    /*
     * Downloads/Streams file from Telegram API (or simulates it).
     */
    fun enqueueDownload(context: Context, fileId: Int, onComplete: (ByteArray?) -> Unit) {
        scope.launch {
            val file = dao.getFileById(fileId) ?: return@launch
            dao.updateFile(file.copy(status = "MENGUNDUH", progress = 0.05f, speed = "Connecting..."))

            val settings = dao.getSettingsDirect() ?: SettingsEntity()

            try {
                if (settings.isSimulationMode) {
                    val bytes = runSimulatedDownload(fileId, file)
                    withContext(Dispatchers.Main) { onComplete(bytes) }
                } else {
                    val bytes = runRealDownload(fileId, file, settings)
                    withContext(Dispatchers.Main) { onComplete(bytes) }
                }
            } catch (e: Exception) {
                Log.e("TelegramManager", "Download failed", e)
                dao.getFileById(fileId)?.let { f ->
                    dao.updateFile(f.copy(status = "GAGAL", speed = "Error: ${e.localizedMessage}"))
                }
                withContext(Dispatchers.Main) { onComplete(null) }
            }
        }
    }

    private suspend fun runSimulatedDownload(fileId: Int, file: FileEntity): ByteArray {
        val totalSteps = 20
        for (step in 1..totalSteps) {
            delay(150)
            val currentProgress = step.toFloat() / totalSteps.toFloat()
            val speedMbps = Random.nextDouble(10.2, 16.5)
            dao.getFileById(fileId)?.let { currentFile ->
                dao.updateFile(
                    currentFile.copy(
                        status = "MENGUNDUH",
                        progress = currentProgress,
                        speed = String.format("%.1f MB/s", speedMbps)
                    )
                )
            }
        }

        dao.getFileById(fileId)?.let { currentFile ->
            dao.updateFile(currentFile.copy(status = "SELESAI", progress = 1.0f, speed = "Downloaded"))
        }

        // Return mock data bytes
        return "Simulated content for ${file.name}".toByteArray()
    }

    private suspend fun runRealDownload(fileId: Int, file: FileEntity, settings: SettingsEntity): ByteArray {
        val botToken = settings.botToken
        val fileIdsString = file.telegramMessageIds ?: throw IllegalArgumentException("No Telegram file references available")
        val fileIds = fileIdsString.split(",").filter { it.isNotEmpty() }

        if (botToken.isEmpty()) {
            throw IllegalArgumentException("Telegram Bot Token is empty.")
        }

        val totalChunks = fileIds.size
        val chunkProgress = FloatArray(totalChunks) { 0f }
        val outputStream = ByteArrayOutputStream()
        val concurrencyLimit = Semaphore(3)

        val chunkBytesMap = mutableMapOf<Int, ByteArray>()

        coroutineScope {
            val jobs = fileIds.mapIndexed { index, telegramFileId ->
                async {
                    concurrencyLimit.withPermit {
                        // Step 1: Get File Path
                        val getFileUrl = "https://api.telegram.org/bot$botToken/getFile?file_id=$telegramFileId"
                        val getFileRequest = Request.Builder().url(getFileUrl).build()

                        client.newCall(getFileRequest).execute().use { response ->
                            if (!response.isSuccessful) {
                                throw Exception("Failed to retrieve file path info for part ${index + 1}")
                            }
                            val json = JSONObject(response.body?.string() ?: "{}")
                            if (!json.getBoolean("ok")) {
                                throw Exception("Telegram getFile error: ${json.optString("description")}")
                            }

                            val result = json.getJSONObject("result")
                            val filePath = result.getString("file_path")

                            // Step 2: Download the Chunk File Bytes
                            val downloadUrl = "https://api.telegram.org/file/bot$botToken/$filePath"
                            val downloadRequest = Request.Builder().url(downloadUrl).build()

                            val startTime = System.currentTimeMillis()

                            client.newCall(downloadRequest).execute().use { downloadResponse ->
                                if (!downloadResponse.isSuccessful) {
                                    throw Exception("Failed to download raw bytes for part ${index + 1}")
                                }
                                val rawBytes = downloadResponse.body?.bytes() ?: throw Exception("Part data empty")
                                
                                synchronized(chunkBytesMap) {
                                    chunkBytesMap[index] = rawBytes
                                }

                                val durationSec = (System.currentTimeMillis() - startTime) / 1000.0
                                val speedMbps = if (durationSec > 0) (rawBytes.size / (1024.0 * 1024.0)) / durationSec else 5.0

                                chunkProgress[index] = 1.0f
                                val totalProgress = chunkProgress.average().toFloat()
                                val speedStr = String.format("%.1f MB/s", speedMbps)

                                dao.getFileById(fileId)?.let { currentFile ->
                                    dao.updateFile(
                                        currentFile.copy(
                                            status = "MENGUNDUH",
                                            progress = totalProgress,
                                            speed = "$speedStr (${index + 1}/$totalChunks active)"
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
            jobs.awaitAll()
        }

        // Reassemble file parts sequentially
        for (i in 0 until totalChunks) {
            val bytesOfPart = chunkBytesMap[i] ?: throw Exception("Missing part assembly data for index $i")
            outputStream.write(bytesOfPart)
        }

        dao.getFileById(fileId)?.let { currentFile ->
            dao.updateFile(currentFile.copy(status = "SELESAI", progress = 1.0f, speed = "Success"))
        }

        return outputStream.toByteArray()
    }
}
