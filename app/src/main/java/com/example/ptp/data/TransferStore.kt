package com.example.ptp.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 数据加载状态，供界面区分 加载中 / 空 / 错误 */
sealed interface StoreState {
    data object Loading : StoreState
    data object Ready : StoreState
    data class Error(val message: String) : StoreState
}

/**
 * 传输历史的持久化：JSON 文件存储（不依赖 Room，方便在任意环境运行）。
 *
 * - 读：启动时 [load]，解析失败给出 Error 状态
 * - 写：每次变更后在 IO 线程整体落盘（数据量小，够用）
 */
class TransferStore(
    private val file: File,
    private val scope: CoroutineScope
) {

    private val _records = MutableStateFlow<List<TransferRecord>>(emptyList())
    val records: StateFlow<List<TransferRecord>> = _records.asStateFlow()

    private val _state = MutableStateFlow<StoreState>(StoreState.Loading)
    val state: StateFlow<StoreState> = _state.asStateFlow()

    fun load() {
        scope.launch(Dispatchers.IO) {
            _state.value = StoreState.Loading
            runCatching {
                if (!file.exists()) emptyList()
                else parse(file.readText(Charsets.UTF_8))
            }.onSuccess { list ->
                // 上次进程被杀时没来得及收尾的记录，标记成失败，避免永远停在“进行中”
                val normalized = list.map {
                    if (it.status == Status.RUNNING) {
                        it.copy(
                            status = Status.FAILED,
                            finishedAt = it.finishedAt ?: System.currentTimeMillis(),
                            error = it.error ?: "上次传输未完成"
                        )
                    } else it
                }
                _records.value = normalized.sortedByDescending { it.startedAt }
                _state.value = StoreState.Ready
            }.onFailure { e ->
                _state.value = StoreState.Error("历史记录读取失败：${e.message}")
            }
        }
    }

    fun refresh() = load()

    fun upsert(record: TransferRecord) {
        val current = _records.value.toMutableList()
        val index = current.indexOfFirst { it.id == record.id }
        if (index >= 0) current[index] = record else current.add(0, record)
        _records.value = current.sortedByDescending { it.startedAt }
        persist()
    }

    fun update(id: String, transform: (TransferRecord) -> TransferRecord) {
        val current = _records.value.toMutableList()
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return
        current[index] = transform(current[index])
        _records.value = current.sortedByDescending { it.startedAt }
        persist()
    }

    fun find(id: String): TransferRecord? = _records.value.firstOrNull { it.id == id }

    fun delete(id: String) {
        _records.value = _records.value.filterNot { it.id == id }
        persist()
    }

    fun clear() {
        _records.value = emptyList()
        persist()
    }

    private fun persist() {
        val snapshot = _records.value
        scope.launch(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                file.writeText(toJson(snapshot).toString(), Charsets.UTF_8)
            }.onFailure { e ->
                _state.value = StoreState.Error("历史记录保存失败：${e.message}")
            }
        }
    }

    private fun toJson(records: List<TransferRecord>): JSONArray {
        val array = JSONArray()
        records.forEach { r ->
            array.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("peerName", r.peerName)
                    put("peerAddress", r.peerAddress)
                    put("fileName", r.fileName)
                    put("sizeBytes", r.sizeBytes)
                    put("transmittedBytes", r.transmittedBytes)
                    put("direction", r.direction.name)
                    put("status", r.status.name)
                    put("startedAt", r.startedAt)
                    put("finishedAt", r.finishedAt ?: JSONObject.NULL)
                    put("sha256", r.sha256 ?: JSONObject.NULL)
                    put("error", r.error ?: JSONObject.NULL)
                    put("textContent", r.textContent ?: JSONObject.NULL)
                    put("resumedBytes", r.resumedBytes)
                }
            )
        }
        return array
    }

    private fun parse(text: String): List<TransferRecord> {
        if (text.isBlank()) return emptyList()
        val array = JSONArray(text)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            runCatching {
                TransferRecord(
                    id = o.getString("id"),
                    peerName = o.optString("peerName"),
                    peerAddress = o.optString("peerAddress"),
                    fileName = o.optString("fileName"),
                    sizeBytes = o.optLong("sizeBytes"),
                    transmittedBytes = o.optLong("transmittedBytes"),
                    direction = Direction.valueOf(o.optString("direction", Direction.SEND.name)),
                    status = Status.valueOf(o.optString("status", Status.SUCCESS.name)),
                    startedAt = o.optLong("startedAt"),
                    finishedAt = if (o.isNull("finishedAt")) null else o.optLong("finishedAt"),
                    sha256 = if (o.isNull("sha256")) null else o.optString("sha256"),
                    error = if (o.isNull("error")) null else o.optString("error"),
                    textContent = if (o.isNull("textContent")) null else o.optString("textContent"),
                    resumedBytes = o.optLong("resumedBytes")
                )
            }.getOrNull()
        }
    }
}
