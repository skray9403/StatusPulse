package com.statuspulse.app.data

import android.content.Context
import android.content.SharedPreferences
import com.statuspulse.app.model.AppSettings
import com.statuspulse.app.model.TaskState
import com.statuspulse.app.model.TaskStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

object StatusRepository {
    private const val PREFS_NAME = "status_pulse_prefs"
    private const val KEY_PORT = "port"
    private const val KEY_AUTO_START = "auto_start_on_boot"
    private const val KEY_AUTO_DISMISS = "auto_dismiss_completed"
    private const val KEY_HISTORY = "task_history_json"
    private const val MAX_HISTORY = 100

    private var prefs: SharedPreferences? = null

    private val _activeTasks = MutableStateFlow<List<TaskStatus>>(emptyList())
    val activeTasks: StateFlow<List<TaskStatus>> = _activeTasks.asStateFlow()

    private val _history = MutableStateFlow<List<TaskStatus>>(emptyList())
    val history: StateFlow<List<TaskStatus>> = _history.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    val serverError: StateFlow<String?> = _serverError.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        _settings.value = AppSettings(
            port = p.getInt(KEY_PORT, 8765).coerceIn(1024, 65535),
            autoStartOnBoot = p.getBoolean(KEY_AUTO_START, false),
            autoDismissCompleted = p.getBoolean(KEY_AUTO_DISMISS, false),
        )
        _history.value = loadHistory(p)
    }

    fun setServerRunning(running: Boolean, error: String? = null) {
        _isServerRunning.value = running
        _serverError.value = error
    }

    fun upsertEvent(
        id: String,
        title: String,
        state: TaskState,
        step: String = "",
        progress: Int? = null,
    ): TaskStatus {
        val now = System.currentTimeMillis()
        val normalizedProgress = progress?.coerceIn(0, 100)
        val existing = _activeTasks.value.find { it.id == id }
        val updated = TaskStatus(
            id = id,
            title = title.ifBlank { existing?.title ?: id },
            state = state,
            step = step,
            progress = normalizedProgress,
            startedAtMillis = existing?.startedAtMillis ?: now,
            updatedAtMillis = now,
        )

        if (state == TaskState.RUNNING) {
            _activeTasks.update { list ->
                val mutable = list.filterNot { it.id == id }.toMutableList()
                mutable.add(0, updated)
                mutable
            }
        } else {
            _activeTasks.update { list -> list.filterNot { it.id == id } }
            _history.update { list ->
                (listOf(updated) + list.filterNot { it.id == id && it.updatedAtMillis == updated.updatedAtMillis })
                    .take(MAX_HISTORY)
            }
            saveHistory()
        }
        return updated
    }

    fun dismissActiveTask(id: String) {
        _activeTasks.update { list -> list.filterNot { it.id == id } }
    }

    fun clearHistory() {
        _history.value = emptyList()
        prefs?.edit()?.remove(KEY_HISTORY)?.apply()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value).let {
            it.copy(port = it.port.coerceIn(1024, 65535))
        }
        _settings.value = next
        prefs?.edit()
            ?.putInt(KEY_PORT, next.port)
            ?.putBoolean(KEY_AUTO_START, next.autoStartOnBoot)
            ?.putBoolean(KEY_AUTO_DISMISS, next.autoDismissCompleted)
            ?.apply()
    }

    private fun saveHistory() {
        val p = prefs ?: return
        val arr = JSONArray()
        _history.value.forEach { task ->
            arr.put(
                JSONObject().apply {
                    put("id", task.id)
                    put("title", task.title)
                    put("state", task.state.name)
                    put("step", task.step)
                    if (task.progress != null) put("progress", task.progress)
                    put("startedAtMillis", task.startedAtMillis)
                    put("updatedAtMillis", task.updatedAtMillis)
                }
            )
        }
        p.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    private fun loadHistory(p: SharedPreferences): List<TaskStatus> {
        val raw = p.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        TaskStatus(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            state = TaskState.fromString(obj.optString("state")),
                            step = obj.optString("step", ""),
                            progress = if (obj.has("progress")) obj.optInt("progress") else null,
                            startedAtMillis = obj.optLong("startedAtMillis", System.currentTimeMillis()),
                            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis()),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
