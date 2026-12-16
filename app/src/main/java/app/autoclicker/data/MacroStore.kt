package app.autoclicker.data

import android.content.Context
import android.util.Log
import app.autoclicker.model.Macro
import app.autoclicker.model.newId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import java.io.File
import java.util.concurrent.Executors

/**
 * Keeps every macro (steps, delays, repeat and start settings) in a JSON file in the
 * app's private storage. Every change is written straight away, so macros survive
 * closing the app, rebooting the phone and app updates.
 */
object MacroStore {
    private const val TAG = "MacroStore"
    private lateinit var file: File
    private val writer = Executors.newSingleThreadExecutor()

    private val _macros = MutableStateFlow<List<Macro>>(emptyList())
    val macros: StateFlow<List<Macro>> = _macros.asStateFlow()

    fun init(context: Context) {
        if (::file.isInitialized) return
        file = File(context.filesDir, "macros.json")
        _macros.value = try {
            if (file.exists()) {
                val arr = JSONArray(file.readText())
                List(arr.length()) { Macro.fromJson(arr.getJSONObject(it)) }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not read saved macros", e)
            emptyList()
        }
    }

    fun get(id: String?): Macro? = _macros.value.firstOrNull { it.id == id }

    fun add(macro: Macro) {
        _macros.update { listOf(macro) + it }
        persist()
    }

    fun update(id: String, transform: (Macro) -> Macro) {
        _macros.update { list ->
            list.map { if (it.id == id) transform(it).copy(updatedAt = System.currentTimeMillis()) else it }
        }
        persist()
    }

    fun delete(id: String) {
        _macros.update { list -> list.filterNot { it.id == id } }
        persist()
    }

    fun duplicate(id: String): Macro? {
        val source = get(id) ?: return null
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = newId(),
            name = uniqueName("${source.name} copy"),
            steps = source.steps.map { it.copy(id = newId()) },
            createdAt = now,
            updatedAt = now,
        )
        _macros.update { list ->
            val index = list.indexOfFirst { it.id == id }
            list.toMutableList().apply { add(index + 1, copy) }
        }
        persist()
        return copy
    }

    /** "Macro 1", "Macro 2", ... the first that is not taken. */
    fun nextName(prefix: String = "Macro"): String {
        val names = _macros.value.map { it.name }.toSet()
        var n = 1
        while ("$prefix $n" in names) n++
        return "$prefix $n"
    }

    private fun uniqueName(base: String): String {
        val names = _macros.value.map { it.name }.toSet()
        if (base !in names) return base
        var n = 2
        while ("$base $n" in names) n++
        return "$base $n"
    }

    private fun persist() {
        val snapshot = _macros.value
        writer.execute {
            try {
                val tmp = File(file.parentFile, "macros.json.tmp")
                tmp.writeText(JSONArray().apply { snapshot.forEach { put(it.toJson()) } }.toString())
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText())
                    tmp.delete()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Could not save macros", e)
            }
        }
    }
}
