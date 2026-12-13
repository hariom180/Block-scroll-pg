package com.secondmind.app.data.local

/** One line of the on-device Gemini activity list. code: HTTP status, 0 = no response, -1 = nothing sent. */
data class AiLogEntry(
    val time: Long,
    val model: String,
    val code: Int,
    val millis: Long,
    val note: String
)
