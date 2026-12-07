package ir.seros.ailin2.engine

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Converts Unicode emojis and keycap symbols into natural spoken Persian phrases
 * when `enableEmojis` is enabled, combining curated TalkBack emojis with
 * 2,200+ Shadyar Khodayari / eSpeak-NG Persian emoji definitions (`assets/models/fa/fa_emoji.tsv`).
 */
object AilinEmojiMapper {

    private val KEYCAP_RE = Regex("([0-9#*])\\uFE0F?\\u20E3")

    @Volatile
    private var activeEmojiMap: Map<String, String> = emptyMap()

    @Volatile
    private var maxEmojiLength: Int = 4

    fun loadFromStream(stream: InputStream): Int {
        val map = HashMap<String, String>(2600)
        var maxLen = 4
        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
            reader.forEachLine { line ->
                val tab = line.indexOf('\t')
                if (tab > 0 && tab + 1 < line.length) {
                    val key = line.substring(0, tab).replace("\uFE0F", "").replace("\uFE0E", "").trim()
                    val label = line.substring(tab + 1).trim()
                    if (key.isNotEmpty() && label.isNotEmpty()) {
                        map[key] = label
                        if (key.length > maxLen) maxLen = key.length
                    }
                }
            }
        }
        map.putAll(EMOJI_MAP)
        maxEmojiLength = maxLen.coerceAtMost(24)
        activeEmojiMap = map
        return map.size
    }

    fun loadFromMap(extraEmojis: Map<String, String>) {
        val map = HashMap<String, String>(extraEmojis.size + EMOJI_MAP.size)
        var maxLen = 4
        for ((k, v) in extraEmojis) {
            val clean = k.replace("\uFE0F", "").replace("\uFE0E", "").trim()
            if (clean.isNotEmpty() && v.isNotEmpty()) {
                map[clean] = v
                if (clean.length > maxLen) maxLen = clean.length
            }
        }
        map.putAll(EMOJI_MAP)
        maxEmojiLength = maxLen.coerceAtMost(24)
        activeEmojiMap = map
    }

    private fun currentMap(): Map<String, String> = activeEmojiMap.ifEmpty { EMOJI_MAP }

    private val EMOJI_MAP: Map<String, String> = mapOf(
        // Faces & Emotions
        "😀" to "لبخند بزرگ",
        "😃" to "لبخند شاد",
        "😄" to "خنده شاد",
        "😁" to "لبخند پرانرژی",
        "😆" to "خنده از ته دل",
        "😅" to "لبخند با عرق",
        "🤣" to "خنده شدید",
        "😂" to "خنده اشک‌بار",
        "🙂" to "لبخند ملایم",
        "🙃" to "لبخند برعکس",
        "😉" to "چشمک",
        "😊" to "لبخند خجالتی",
        "😇" to "لبخند معصوم",
        "🥰" to "لبخند عاشقانه",
        "😍" to "چشم قلبی",
        "🤩" to "چشم ستاره‌ای",
        "😘" to "بوسه",
        "😗" to "بوس",
        "😚" to "بوسه با چشم بسته",
        "😋" to "لذیذ",
        "😛" to "زبان بیرون",
        "😜" to "چشمک و زبان",
        "🤪" to "شکلک بامزه",
        "😝" to "شوخی",
        "🤑" to "چشم دلاری",
        "🤗" to "آغوش گرم",
        "🤭" to "خنده زیر لب",
        "🤫" to "هیس سکوت",
        "🤔" to "در حال فکر",
        "🤐" to "زیپ دهان",
        "🤨" to "ابرو بالا",
        "😐" to "بی‌حالت",
        "😑" to "بی‌تفاوت",
        "😶" to "بدون دهان",
        "😏" to "پوزخند",
        "😒" to "ناراضی",
        "🙄" to "چشم چرخاندن",
        "😬" to "استرس",
        "😌" to "آرامش",
        "😔" to "غمگین",
        "😪" to "خواب‌آلود",
        "🤤" to "آب دهان",
        "😴" to "در حال خواب",
        "😷" to "ماسک",
        "🤒" to "تب‌دار",
        "🤕" to "سر باندپیچی",
        "🤢" to "حالت تهوع",
        "🤮" to "استفراغ",
        "🤧" to "عطسه",
        "🥵" to "داغ و گرمازده",
        "🥶" to "یخ‌زده",
        "🥴" to "گیج",
        "😵" to "سرگیجه",
        "🤯" to "انفجار مغز",
        "🤠" to "کلاه کابوی",
        "🥳" to "جشن و شادی",
        "😎" to "عینک آفتابی",
        "🤓" to "عینکی باهوش",
        "🧐" to "دقت و بررسی",
        "😕" to "گیج و متعجب",
        "😟" to "نگران",
        "🙁" to "ناراحت",
        "☹" to "اخم",
        "😮" to "تعجب",
        "😯" to "متحیر",
        "😲" to "شوکه",
        "😳" to "سرخ از خجالت",
        "🥺" to "چشم التماسی",
        "😦" to "دلواپس",
        "😧" to "پریشان",
        "😨" to "ترسیده",
        "😰" to "نگران و عرق‌کرده",
        "😥" to "ناراحت و آسوده",
        "😢" to "اشک غم",
        "😭" to "گریه شدید",
        "😱" to "وحشت‌زده",
        "😖" to "کلافه",
        "😣" to "درمانده",
        "😞" to "ناامید",
        "😓" to "خسته",
        "😩" to "خسته و نالان",
        "😫" to "کلافه شدید",
        "🥱" to "خمیازه",
        "😤" to "عصبانی با بخار",
        "😡" to "خشمگین",
        "😠" to "عصبانی",
        "🤬" to "فحش و خشم",
        "😈" to "شیطانک خندان",
        "💀" to "جمجمه",
        "💩" to "ایموجی شوخی",
        "🤡" to "دلقک",
        "👻" to "روح",
        "👽" to "آدم‌فضایی",
        "🤖" to "ربات",
        "🫶" to "قلب با دست",
        // Hands & Gestures
        "👋" to "دست تکان دادن",
        "🤚" to "کف دست",
        "✋" to "دست بالا",
        "👌" to "عالی",
        "🤌" to "جمع دست",
        "🤏" to "کم و کوچک",
        "✌" to "علامت پیروزی",
        "🤞" to "آرزوی شانس",
        "🤟" to "دوستت دارم",
        "🤘" to "علامت راک",
        "🤙" to "تماس بگیر",
        "👈" to "اشاره به چپ",
        "👉" to "اشاره به راست",
        "👆" to "اشاره به بالا",
        "👇" to "اشاره به پایین",
        "☝" to "اشاره بالا",
        "👍" to "لایک",
        "👎" to "دیسلایک",
        "✊" to "مشت گره‌کرده",
        "👊" to "مشت",
        "👏" to "تشویق و دست زدن",
        "🙌" to "شادی با دو دست",
        "👐" to "دستان باز",
        "🤝" to "دست دادن",
        "🙏" to "تشکر و دعا",
        "💪" to "قدرت بازو",
        // Hearts & Love
        "❤" to "قلب قرمز",
        "♥" to "قلب",
        "🧡" to "قلب نارنجی",
        "💛" to "قلب زرد",
        "💚" to "قلب سبز",
        "💙" to "قلب آبی",
        "💜" to "قلب بنفش",
        "🖤" to "قلب مشکی",
        "🤍" to "قلب سفید",
        "🤎" to "قلب قهوه‌ای",
        "💔" to "قلب شکسته",
        "❣" to "قلب تعجب",
        "💕" to "دو قلب",
        "💞" to "قلب‌های چرخان",
        "💓" to "تپش قلب",
        "💗" to "قلب درخشان",
        "💖" to "قلب ستاره‌ای",
        "💘" to "تیر در قلب",
        "💝" to "قلب هدیه",
        "💋" to "رد بوسه",
        // Nature, Symbols & Popular Objects
        "🔥" to "آتش",
        "✨" to "درخشش",
        "⭐" to "ستاره",
        "🌟" to "ستاره درخشان",
        "💫" to "شهاب‌سنگ",
        "💥" to "انفجار",
        "💯" to "صد در صد",
        "💢" to "علامت عصبانیت",
        "💤" to "خواب",
        "🎉" to "جشن و شادی",
        "🎊" to "کاغذ رنگی جشن",
        "🎈" to "بادکنک",
        "🎁" to "هدیه",
        "🏆" to "جام قهرمانی",
        "🥇" to "مدال طلا",
        "🥈" to "مدال نقره",
        "🥉" to "مدال برنز",
        "⚽" to "توپ فوتبال",
        "🎵" to "نت موسیقی",
        "🎶" to "نوای موسیقی",
        "🎤" to "میکروفون",
        "🎧" to "هدفون",
        "🔊" to "بلندگو پرصدا",
        "🔇" to "بی‌صدا",
        "🔔" to "زنگ اعلان",
        "🔕" to "زنگ خاموش",
        "📢" to "بلندگوی اعلان",
        "📱" to "گوشی موبایل",
        "📲" to "تماس موبایل",
        "☎" to "تلفن",
        "📞" to "گوشی تلفن",
        "💻" to "لپ‌تاپ",
        "⌨" to "کیبورد",
        "📷" to "دوربین",
        "🎥" to "دوربین فیلم‌برداری",
        "📺" to "تلویزیون",
        "🔋" to "باتری",
        "🔌" to "دوشاخه برق",
        "💡" to "لامپ ایده",
        "🔒" to "قفل بسته",
        "🔓" to "قفل باز",
        "🔑" to "کلید",
        "🔍" to "ذره بین جستجو",
        "🔎" to "ذره بین",
        "📌" to "پین",
        "📍" to "مکان روی نقشه",
        "✉" to "پاکت نامه",
        "📩" to "پیام دریافتی",
        "📤" to "ارسال",
        "📥" to "صندوق ورودی",
        "📝" to "یادداشت",
        "📅" to "تقویم",
        "⏰" to "ساعت زنگ‌دار",
        "⏳" to "ساعت شنی",
        "🌐" to "کره زمین و اینترنت",
        "☀" to "آفتاب",
        "🌙" to "ماه",
        "☁" to "ابر",
        "🌧" to "باران",
        "❄" to "دانه برف",
        "⚡" to "صاعقه",
        "🌈" to "رنگین‌کمان",
        "🌹" to "گل رز",
        "🌸" to "شکوفه",
        "🌺" to "گل",
        "🌷" to "گل لاله",
        "☕" to "فنجان قهوه",
        "🍵" to "فنجان چای",
        "🎂" to "کیک تولد",
        "🍕" to "پیتزا",
        "🚗" to "خودرو",
        "✈" to "هواپیما",
        "🚀" to "موشک",
        "✅" to "تیک سبز",
        "☑" to "تیک انتخاب",
        "✔" to "تیک",
        "❌" to "ضربدر قرمز",
        "❎" to "ضربدر",
        "⚠" to "هشدار",
        "🚫" to "ممنوع",
        "⛔" to "ورود ممنوع",
        "❗" to "علامت تعجب",
        "❓" to "علامت سوال",
        "➕" to "بعلاوه",
        "➖" to "منها",
        "➡" to "فلش راست",
        "⬅" to "فلش چپ",
        "⬆" to "فلش بالا",
        "⬇" to "فلش پایین",
        "▶" to "پخش",
        "⏸" to "توقف موقت",
        "⏹" to "توقف",
        "ℹ" to "اطلاعات",
        "🇮🇷" to "پرچم ایران",
        "🇺🇸" to "پرچم آمریکا",
    )

    private val KEYCAP_NAMES = mapOf(
        "0" to "کلید صفر",
        "1" to "کلید یک",
        "2" to "کلید دو",
        "3" to "کلید سه",
        "4" to "کلید چهار",
        "5" to "کلید پنج",
        "6" to "کلید شش",
        "7" to "کلید هفت",
        "8" to "کلید هشت",
        "9" to "کلید نه",
        "*" to "کلید ستاره",
        "#" to "کلید مربع",
    )

    private fun isIgnoredModifier(cp: Int): Boolean {
        return cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || cp in 0x1F3FB..0x1F3FF
    }

    private fun isUnknownEmojiOrSymbol(cp: Int): Boolean {
        return cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF
    }

    private fun isSymbolTrigger(cp: Int): Boolean {
        return (cp > 0x2000 && cp !in 0x200C..0x2026) ||
            cp == 0x00A9 || cp == 0x00AE || cp == 0x00B0 || cp == 0x00B1 || cp == 0x00D7 || cp == 0x00F7
    }

    fun replaceEmojis(text: String): String {
        if (text.isEmpty()) return text
        // Handle keycaps like 1️⃣ first
        val s = KEYCAP_RE.replace(text) { m ->
            val label = KEYCAP_NAMES[m.groupValues[1]] ?: "کلید ${m.groupValues[1]}"
            "، $label، "
        }
        // Quick scan check: avoid allocations if no high/symbol codepoints exist
        var hasSpecial = false
        var checkIdx = 0
        while (checkIdx < s.length) {
            val cp = s.codePointAt(checkIdx)
            if (isSymbolTrigger(cp)) {
                hasSpecial = true
                break
            }
            checkIdx += Character.charCount(cp)
        }
        if (!hasSpecial) return s

        val emojiMap = currentMap()
        val maxLen = maxEmojiLength
        val sb = StringBuilder(s.length + 16)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val step = Character.charCount(cp)

            if (isIgnoredModifier(cp)) {
                i += step
                continue
            }

            // Longest match for ZWJ/multi-codepoint emojis when next codepoint might extend a sequence
            if (cp > 0x2000) {
                var matchedLabel: String? = null
                var matchedEnd = -1
                val limit = (i + maxLen + 4).coerceAtMost(s.length)
                val probe = StringBuilder(maxLen)
                var j = i
                while (j < limit) {
                    val cpJ = s.codePointAt(j)
                    val stepJ = Character.charCount(cpJ)
                    if (cpJ == 0xFE0F || cpJ == 0xFE0E) {
                        j += stepJ
                        // Keep consuming trailing variation selectors in span
                        continue
                    }
                    // Break sequence unless we're extending with ZWJ, regional indicator, or right after ZWJ
                    if (j > i && probe.lastOrNull() != '\u200D' &&
                        cpJ != 0x200D &&
                        !(cp in 0x1F1E6..0x1F1FF && cpJ in 0x1F1E6..0x1F1FF) &&
                        cpJ !in 0x1F3FB..0x1F3FF
                    ) {
                        break
                    }
                    probe.appendCodePoint(cpJ)
                    j += stepJ
                    val candidate = emojiMap[probe.toString()]
                    if (candidate != null) {
                        matchedLabel = candidate
                        matchedEnd = j
                    }
                }
                if (matchedLabel != null && matchedEnd > i) {
                    sb.append("، ").append(matchedLabel).append("، ")
                    i = matchedEnd
                    continue
                }
            }

            // Flag fallback (2 regional indicators)
            if (cp in 0x1F1E6..0x1F1FF && i + step < s.length) {
                val cp2 = s.codePointAt(i + step)
                if (cp2 in 0x1F1E6..0x1F1FF) {
                    val step2 = Character.charCount(cp2)
                    val flag = s.substring(i, i + step + step2)
                    val label = emojiMap[flag] ?: "پرچم"
                    sb.append("، ").append(label).append("، ")
                    i += step + step2
                    continue
                }
            }

            val chStr = s.substring(i, i + step)
            val mapped = emojiMap[chStr]
            if (mapped != null) {
                sb.append("، ").append(mapped).append("، ")
                i += step
                continue
            }

            if (isUnknownEmojiOrSymbol(cp)) {
                sb.append("، شکلک، ")
                i += step
                continue
            }

            sb.appendCodePoint(cp)
            i += step
        }
        return sb.toString()
    }
}
