package ir.seros.ailin2.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class AppThemeMode(val labelFa: String) {
    LIGHT("روشن"),
    DARK("تیره"),
    HIGH_CONTRAST("کنتراست بالا"),
}

enum class FaVoice(val id: String, val voiceIndex: Long, val labelFa: String) {
    AILIN("ailin2", 4L, "آیلین ۲"),
}

data class VoiceTuning(
    val speed: Float = 1.08f,
    val pitchSemitones: Float = 0.0f,
    val pitchRange: Float = 1.00f,
    val gainDb: Float = 0.0f,
)

data class DictEntry(
    val source: String,
    val replacement: String,
    val note: String = "",
)

data class SettingsState(
    val faVoice: FaVoice = FaVoice.AILIN,
    val voiceTuning: VoiceTuning = VoiceTuning(speed = 1.08f, pitchSemitones = 0.0f, pitchRange = 1.00f, gainDb = 0.0f),
    val convertNumbers: Boolean = true,
    val enableEnglishIpa: Boolean = true,
    val enableEmojis: Boolean = true,
    val enableStudioFilter: Boolean = true,
    val enableKeyboardNames: Boolean = true,
    val enablePhraseCache: Boolean = true,
    val autoBalanceLoudness: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val customDictionary: List<DictEntry> = DEFAULT_CUSTOM_DICT,
) {
    val activeFaTuning: VoiceTuning get() = voiceTuning
    val speed: Float get() = voiceTuning.speed
    val pitchSemitones: Float get() = voiceTuning.pitchSemitones
    val pitchRange: Float get() = voiceTuning.pitchRange
}

val DEFAULT_CUSTOM_DICT = emptyList<DictEntry>()

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ailin2_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private fun load(): SettingsState {
        val themeName = prefs.getString("theme_mode", AppThemeMode.LIGHT.name) ?: AppThemeMode.LIGHT.name
        val theme = runCatching { AppThemeMode.valueOf(themeName) }.getOrDefault(AppThemeMode.LIGHT)

        val tuning = VoiceTuning(
            speed = prefs.getFloat("ailin_speed", 1.08f).coerceIn(0.65f, 3.5f),
            pitchSemitones = prefs.getFloat("ailin_pitch_st", 0.0f).coerceIn(-6.0f, 6.0f),
            pitchRange = prefs.getFloat("ailin_pitch_range", 1.00f).coerceIn(0.70f, 1.40f),
            gainDb = prefs.getFloat("ailin_gain_db", 0.0f).coerceIn(-6.0f, 6.0f),
        )

        val dictJson = prefs.getString("custom_dict", null)
        val dict = if (dictJson != null) DictionarySerializer.parseFlexible(dictJson) else DEFAULT_CUSTOM_DICT
        return SettingsState(
            faVoice = FaVoice.AILIN,
            voiceTuning = tuning,
            convertNumbers = prefs.getBoolean("convert_numbers", true),
            enableEnglishIpa = true,
            enableEmojis = prefs.getBoolean("enable_emojis", true),
            enableStudioFilter = prefs.getBoolean("enable_studio_filter", true),
            enableKeyboardNames = prefs.getBoolean("enable_keyboard_names", true),
            enablePhraseCache = prefs.getBoolean("enable_phrase_cache", true),
            autoBalanceLoudness = true,
            themeMode = theme,
            customDictionary = dict,
        )
    }

    fun update(transform: (SettingsState) -> SettingsState) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit()
            .putFloat("ailin_speed", next.voiceTuning.speed)
            .putFloat("ailin_pitch_st", next.voiceTuning.pitchSemitones)
            .putFloat("ailin_pitch_range", next.voiceTuning.pitchRange)
            .putFloat("ailin_gain_db", next.voiceTuning.gainDb)
            .putBoolean("convert_numbers", next.convertNumbers)
            .putBoolean("enable_english_ipa", next.enableEnglishIpa)
            .putBoolean("enable_emojis", next.enableEmojis)
            .putBoolean("enable_studio_filter", next.enableStudioFilter)
            .putBoolean("enable_keyboard_names", next.enableKeyboardNames)
            .putBoolean("enable_phrase_cache", next.enablePhraseCache)
            .putBoolean("auto_balance_loudness", next.autoBalanceLoudness)
            .putString("theme_mode", next.themeMode.name)
            .putString("custom_dict", DictionarySerializer.toCompactJson(next.customDictionary))
            .apply()
    }

    fun addDictEntry(source: String, replacement: String, note: String = "دلخواه") {
        val s = source.trim()
        val r = replacement.trim()
        if (s.isEmpty() || r.isEmpty()) return
        update { cur ->
            val filtered = cur.customDictionary.filterNot { it.source.equals(s, ignoreCase = true) }
            cur.copy(customDictionary = listOf(DictEntry(s, r, note.ifBlank { "دلخواه" })) + filtered)
        }
    }

    fun updateDictEntry(oldSource: String, newSource: String, newReplacement: String, note: String) {
        val s = newSource.trim()
        val r = newReplacement.trim()
        if (s.isEmpty() || r.isEmpty()) return
        update { cur ->
            val updated = cur.customDictionary.mapNotNull { entry ->
                when {
                    entry.source == oldSource -> DictEntry(s, r, note.ifBlank { entry.note.ifBlank { "دلخواه" } })
                    entry.source.equals(s, ignoreCase = true) -> null
                    else -> entry
                }
            }
            cur.copy(customDictionary = updated)
        }
    }

    fun removeDictEntry(source: String) {
        update { cur ->
            cur.copy(customDictionary = cur.customDictionary.filterNot { it.source == source })
        }
    }

    fun exportDictionaryJson(): String = DictionarySerializer.toPrettyJson(_state.value.customDictionary)

    fun importDictionary(raw: String): Int {
        val imported = DictionarySerializer.parseFlexible(raw)
        if (imported.isEmpty()) return 0
        update { cur ->
            val merged = LinkedHashMap<String, DictEntry>()
            for (e in imported) merged[e.source.lowercase()] = e
            for (e in cur.customDictionary) {
                val key = e.source.lowercase()
                if (key !in merged) merged[key] = e
            }
            cur.copy(customDictionary = merged.values.toList())
        }
        return imported.size
    }
}

object DictionarySerializer {
    private fun escapeJson(s: String): String = buildString(s.length + 4) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    fun toCompactJson(entries: List<DictEntry>): String = buildString {
        append('[')
        entries.forEachIndexed { idx, e ->
            if (idx > 0) append(',')
            append("{\"source\":\"").append(escapeJson(e.source))
                .append("\",\"replacement\":\"").append(escapeJson(e.replacement))
                .append("\",\"note\":\"").append(escapeJson(e.note))
                .append("\"}")
        }
        append(']')
    }

    fun toPrettyJson(entries: List<DictEntry>): String = buildString {
        append("[\n")
        entries.forEachIndexed { idx, e ->
            append("  {\n")
            append("    \"source\": \"").append(escapeJson(e.source)).append("\",\n")
            append("    \"replacement\": \"").append(escapeJson(e.replacement)).append("\",\n")
            append("    \"note\": \"").append(escapeJson(e.note)).append("\"\n")
            append("  }")
            if (idx < entries.lastIndex) append(',')
            append('\n')
        }
        append(']')
    }

    fun parseFlexible(raw: String): List<DictEntry> {
        val trimmed = raw.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("[")) {
            return runCatching {
                val arr = JSONArray(trimmed)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val s = obj.optString("source", "").trim()
                        val r = obj.optString("replacement", "").trim()
                        if (s.isNotEmpty() && r.isNotEmpty()) {
                            add(DictEntry(s, r, obj.optString("note", "وارد شده")))
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
        if (trimmed.startsWith("{")) {
            return runCatching {
                val obj = JSONObject(trimmed)
                buildList {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next().trim()
                        val v = obj.optString(k, "").trim()
                        if (k.isNotEmpty() && v.isNotEmpty()) add(DictEntry(k, v, "وارد شده"))
                    }
                }
            }.getOrDefault(emptyList())
        }
        return buildList {
            for (line in trimmed.lineSequence()) {
                val l = line.trim()
                if (l.isEmpty() || l.startsWith("#")) continue
                val parts = when {
                    '\t' in l -> l.split('\t', limit = 3)
                    '=' in l -> l.split('=', limit = 2)
                    else -> continue
                }
                val s = parts[0].trim()
                val r = parts.getOrNull(1)?.trim().orEmpty()
                val note = parts.getOrNull(2)?.trim().orEmpty().ifEmpty { "وارد شده" }
                if (s.isNotEmpty() && r.isNotEmpty()) add(DictEntry(s, r, note))
            }
        }
    }
}
