package com.example.data.telegram

class SegmentJob(
    val segmentId: Int,
    val offset: Long,
    val length: Long,
    val partIndex: Int,
    val totalParts: Int
)
