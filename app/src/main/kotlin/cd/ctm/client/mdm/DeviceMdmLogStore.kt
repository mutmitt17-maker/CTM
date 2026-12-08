package cd.ctm.client.mdm

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class DeviceMdmLogEntry(
    val timestamp: String,
    val tag: String,
    val message: String,
)

/**
 * Journal local des événements DPC / MDM (affiché dans « Journaux des apps & MDM »).
 */
class DeviceMdmLogStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val formatter = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")

    @Synchronized
    fun append(tag: String, message: String) {
        val ts = Instant.now().atZone(ZoneId.systemDefault()).format(formatter)
        val cleanTag = tag.replace("|", "/").trim()
        val cleanMsg = message.replace("\n", " ").replace("|", "/").trim()
        val current = prefs.getString(KEY_LOGS, "").orEmpty()
            .lineSequence()
            .filter { it.isNotBlank() }
            .toMutableList()
        current.add(0, "$ts|$cleanTag|$cleanMsg")
        val trimmed = current.take(MAX_ENTRIES).joinToString("\n")
        prefs.edit().putString(KEY_LOGS, trimmed).apply()
    }

    @Synchronized
    fun list(): List<DeviceMdmLogEntry> {
        val raw = prefs.getString(KEY_LOGS, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("|", limit = 3)
                if (parts.size == 3) {
                    DeviceMdmLogEntry(timestamp = parts[0], tag = parts[1], message = parts[2])
                } else {
                    null
                }
            }
            .toList()
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_LOGS).apply()
    }

    companion object {
        private const val PREFS_NAME = "ctm_mdm_logs"
        private const val KEY_LOGS = "entries_v1"
        private const val MAX_ENTRIES = 100
    }
}
