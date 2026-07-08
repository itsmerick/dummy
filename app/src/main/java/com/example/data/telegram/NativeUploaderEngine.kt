package com.example.data.telegram

import android.util.Log

class NativeUploaderEngine {
    
    companion object {
        init {
            try {
                System.loadLibrary("teledrive_uploader")
                Log.i("NativeUploaderEngine", "libteledrive_uploader loaded successfully")
            } catch (e: UnsatisfiedLinkError) {
                Log.e("NativeUploaderEngine", "Failed to load libteledrive_uploader", e)
            }
        }
    }

    external fun initSession(fileSize: Long, fileName: String, maxConnections: Int, minSplitSize: Int): Long
    external fun getSegmentToUpload(sessionId: Long): SegmentJob?
    external fun getSegmentToUploadBuffer(sessionId: Long, buffer: java.nio.ByteBuffer): Boolean
    external fun updateSegmentProgress(sessionId: Long, segmentId: Int, uploadedBytes: Long)
    external fun finishSegment(sessionId: Long, segmentId: Int, success: Boolean, telegramFileId: String?)
    external fun getSessionStatusBuffer(sessionId: Long, floatBuffer: java.nio.ByteBuffer, stringBuffer: Array<String>): Int

    external fun freeSession(sessionId: Long)
}
