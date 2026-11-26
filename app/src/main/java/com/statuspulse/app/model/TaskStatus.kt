package com.statuspulse.app.model

enum class TaskState {
    RUNNING,
    SUCCESS,
    ERROR;

    companion object {
        fun fromString(raw: String?): TaskState = when (raw?.trim()?.lowercase()) {
            "success", "done", "completed", "ok" -> SUCCESS
            "error", "failed", "fail" -> ERROR
            else -> RUNNING
        }
    }
}

data class TaskStatus(
    val id: String,
    val title: String,
    val state: TaskState,
    val step: String = "",
    val progress: Int? = null,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class AppSettings(
    val port: Int = 8765,
    val autoStartOnBoot: Boolean = false,
    val autoDismissCompleted: Boolean = false,
)
