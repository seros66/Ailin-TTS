package ir.seros.ailin2.data

import android.content.Context
import android.os.UserManager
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

enum class FaVoice(
    val id: String,
    val profileId: Int,
    val faVoiceIndex: Long,
    val enVoiceIndex: Long,
    val faPitchSt: Float,
    val enPitchSt: Float,
    val faPitchRange: Float,
    val enPitchRange: Float,
    val labelFa: String,
    val subtitleFa: String,
    val sampleSentenceFa: String,
) {
    VELVET(
        id = "velvet",
        profileId = 0,
        faVoiceIndex = 4L,
        enVoiceIndex = 5L,
        faPitchSt = -2.90f,
        enPitchSt = -5.00f,
        faPitchRange = 0.672f,
        enPitchRange = 0.595f,
        labelFa = "آیلین یک",
        subtitleFa = "صدای مخملی و نرم با وضوح کامل",
        sampleSentenceFa = "سلام! صدای آیلین یک با لحن نرم و مخملی برای مطالعه کتاب، پیام‌ها و استفاده روزمره طراحی شده است.",
    ),
    CLASSIC(
        id = "classic",
        profileId = 1,
        faVoiceIndex = 4L,
        enVoiceIndex = 5L,
        faPitchSt = -0.30f,
        enPitchSt = -2.55f,
        faPitchRange = 1.06f,
        enPitchRange = 0.86f,
        labelFa = "آیلین دو",
        subtitleFa = "صدای شفاف و پرطراوت",
        sampleSentenceFa = "درود! امروز هوا دلپذیر است و ساعت نه و سی دقیقه برای مرور خبرها و پیام‌های Telegram آماده هستیم.",
    ),
    LEGACY_V1(
        id = "legacy",
        profileId = 2,
        faVoiceIndex = 6L,
        enVoiceIndex = 6L,
        faPitchSt = 0.00f,
        enPitchSt = 0.00f,
        faPitchRange = 1.02f,
        enPitchRange = 1.02f,
        labelFa = "آیلین سه",
        subtitleFa = "صدای کلاسیک نسخه اولیه",
        sampleSentenceFa = "وقت بخیر! چهارشنبه و پنجشنبه بیشترین سرعت و شفافیت را در خواندن متن‌های فارسی و انگلیسی تجربه می‌کنید.",
    ),
    AILIN_4(
        id = "ailin4",
        profileId = 3,
        faVoiceIndex = 7L,
        enVoiceIndex = 7L,
        faPitchSt = -1.20f,
        enPitchSt = -1.60f,
        faPitchRange = 0.86f,
        enPitchRange = 0.86f,
        labelFa = "آیلین چهار",
        subtitleFa = "صدای متعادل و خوش‌آهنگ استودیویی",
        sampleSentenceFa = "خوش آمدید! گوشی Samsung با اینترنت Wi-Fi و برنامه WhatsApp بدون مکث و کاملاً واضح خوانده می‌شود.",
    ),
    AILIN_5(
        id = "ailin5",
        profileId = 4,
        faVoiceIndex = 8L,
        enVoiceIndex = 8L,
        faPitchSt = -1.40f,
        enPitchSt = -1.70f,
        faPitchRange = 0.84f,
        enPitchRange = 0.84f,
        labelFa = "آیلین پنج",
        subtitleFa = "صدای گرم، متین و یکدست",
        sampleSentenceFa = "روز خوبی داشته باشید! تلفظ کلمات پرکاربرد مانند Android و Google در این حالت کاملاً یکپارچه و آرام است.",
    );

    val voiceIndex: Long get() = faVoiceIndex

    companion object {
        fun fromId(raw: String?): FaVoice = when (raw?.trim()?.lowercase()) {
            "classic", "ailin2" -> CLASSIC
            "legacy", "legacy_v1", "ailin3" -> LEGACY_V1
            "ailin4", "blend4" -> AILIN_4
            "ailin5", "parisa_deep" -> AILIN_5
            else -> VELVET
        }
    }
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
    val faVoice: FaVoice = FaVoice.VELVET,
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
    private val appCtx = context.applicationContext
    private val dpCtx = appCtx.createDeviceProtectedStorageContext()
    private val prefs = run {
        val unlocked = runCatching {
            appCtx.getSystemService(UserManager::class.java)?.isUserUnlocked ?: true
        }.getOrDefault(true)
        if (unlocked) {
            val dp = dpCtx.getSharedPreferences("ailin2_prefs", Context.MODE_PRIVATE)
            if (!dp.getBoolean("_dp_migrated", false)) {
                runCatching { dpCtx.moveSharedPreferencesFrom(appCtx, "ailin2_prefs") }
                dpCtx.getSharedPreferences("ailin2_prefs", Context.MODE_PRIVATE)
                    .edit().putBoolean("_dp_migrated", true).apply()
            }
        }
        dpCtx.getSharedPreferences("ailin2_prefs", Context.MODE_PRIVATE)
    }
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private fun load(): SettingsState {
        val themeName = prefs.getString("theme_mode", AppThemeMode.LIGHT.name) ?: AppThemeMode.LIGHT.name
        val theme = runCatching { AppThemeMode.valueOf(themeName) }.getOrDefault(AppThemeMode.LIGHT)
        val faVoice = FaVoice.fromId(prefs.getString("fa_voice", FaVoice.VELVET.id))

        if (!prefs.getBoolean("_velvet_cal_v2", false)) {
            prefs.edit()
                .putFloat("ailin_pitch_st", 0.0f)
                .putFloat("ailin_pitch_range", 1.00f)
                .putBoolean("_velvet_cal_v2", true)
                .apply()
        }

        val tuning = VoiceTuning(
            speed = prefs.getFloat("ailin_speed", 1.08f).coerceIn(0.65f, 3.5f),
            pitchSemitones = prefs.getFloat("ailin_pitch_st", 0.0f).coerceIn(-6.0f, 6.0f),
            pitchRange = prefs.getFloat("ailin_pitch_range", 1.00f).coerceIn(0.70f, 1.40f),
            gainDb = prefs.getFloat("ailin_gain_db", 0.0f).coerceIn(-6.0f, 6.0f),
        )

        val dictJson = prefs.getString("custom_dict", null)
        val dict = if (dictJson != null) DictionarySerializer.parseFlexible(dictJson) else DEFAULT_CUSTOM_DICT
        return SettingsState(
            faVoice = faVoice,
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
        val prev = _state.value
        val next = transform(prev)
        _state.value = next
        val ed = prefs.edit()
            .putString("fa_voice", next.faVoice.id)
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
        if (next.customDictionary !== prev.customDictionary) {
            ed.putString("custom_dict", DictionarySerializer.toCompactJson(next.customDictionary))
        }
        ed.apply()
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
