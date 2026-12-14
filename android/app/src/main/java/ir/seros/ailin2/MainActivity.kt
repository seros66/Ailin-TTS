package ir.seros.ailin2

import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.seros.ailin2.data.FaVoice
import ir.seros.ailin2.data.SettingsState
import ir.seros.ailin2.engine.AvaEngine
import ir.seros.ailin2.engine.SimpleAudioPlayer
import ir.seros.ailin2.ui.screens.AboutScreen
import ir.seros.ailin2.ui.screens.DictionaryScreen
import ir.seros.ailin2.ui.screens.ReaderScreen
import ir.seros.ailin2.ui.screens.VoiceSettingsScreen
import ir.seros.ailin2.ui.theme.AvaIcons
import ir.seros.ailin2.ui.theme.AvaTheme
import ir.seros.ailin2.ui.theme.LocalAvaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

private enum class AvaScreen(val title: String) {
    READER("آیلین"),
    SETTINGS("تنظیمات"),
    DICTIONARY("واژه‌نامه"),
    ABOUT("درباره آیلین"),
}

class MainActivity : ComponentActivity() {

    private val player = SimpleAudioPlayer()
    private val sharedTextState = mutableStateOf<String?>(null)
    private val playGen = AtomicLong(0L)

    private val exportDictLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val app = application as AvaApp
        runCatching {
            val json = app.settingsStore.exportDictionaryJson()
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, "واژه‌نامه ذخیره شد.", Toast.LENGTH_LONG).show()
        }.onFailure {
            Toast.makeText(this, "خطا در ذخیره: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    private val importDictLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val app = application as AvaApp
        runCatching {
            val raw = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val count = app.settingsStore.importDictionary(raw)
            if (count > 0) {
                app.engine.clearPhraseCache()
                Toast.makeText(this, "$count واژه وارد شد.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "فایل واژه‌نامه معتبر یافت نشد.", Toast.LENGTH_LONG).show()
            }
        }.onFailure {
            Toast.makeText(this, "خطا در خواندن فایل: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        val app = application as AvaApp
        setContent {
            val settings by app.settingsStore.state.collectAsState()
            AvaTheme(mode = settings.themeMode) {
                AvaMainShell(
                    app = app,
                    settings = settings,
                    sharedText = sharedTextState.value,
                    onConsumeSharedText = { sharedTextState.value = null },
                    onOpenTtsSettings = { openAndroidTtsSettings() },
                    onExportDict = { exportDictLauncher.launch("ailin2-dictionary.json") },
                    onImportDict = { importDictLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onSpeakText = { text, voiceOverride, onState ->
                        val effSettings = if (voiceOverride != null) settings.copy(faVoice = voiceOverride) else settings
                        speakStreaming(app.engine, text, effSettings, faVoiceOverride = voiceOverride, onFinished = onState)
                    },
                    onStopSpeaking = { stopSpeaking() },
                    onPasteClipboard = { readClipboard() },
                    onSaveWav = { text -> saveWavToDownloads(app.engine, text, settings) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val txt = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!txt.isNullOrBlank()) {
                sharedTextState.value = txt.trim()
            }
        }
    }

    private fun openAndroidTtsSettings() {
        val intent = Intent("com.android.settings.TTS_SETTINGS").apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, "از تنظیمات گوشی بخش Text-to-speech را باز کرده و آیلین را انتخاب کنید.", Toast.LENGTH_LONG).show()
        }
    }

    private fun readClipboard(): String {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        return cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
    }

    private fun stopSpeaking() {
        playGen.incrementAndGet()
        player.stop()
    }

    private fun speakStreaming(
        engine: AvaEngine,
        text: String,
        settings: SettingsState,
        faVoiceOverride: FaVoice? = null,
        onFinished: () -> Unit,
    ): Job {
        val myGen = playGen.incrementAndGet()
        val isCancelled = { playGen.get() != myGen }
        player.stop()

        return kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            val track = player.startStream()
            try {
                engine.synthesizeStreamingPcm16(
                    rawText = text,
                    settings = settings,
                    faVoiceOverride = faVoiceOverride,
                    isCancelled = isCancelled,
                ) { pcm ->
                    if (isCancelled()) return@synthesizeStreamingPcm16 false
                    player.writeChunk(track, pcm, isCancelled)
                    !isCancelled()
                }
            } finally {
                player.finishStream(track, isCancelled)
                withContext(Dispatchers.Main) {
                    onFinished()
                }
            }
        }
    }

    private fun saveWavToDownloads(engine: AvaEngine, text: String, settings: SettingsState) {
        if (text.isBlank()) {
            Toast.makeText(this, "ابتدا متنی برای ذخیره وارد کنید.", Toast.LENGTH_SHORT).show()
            return
        }
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            val pcm = engine.synthesizeAllPcm16(text, settings)
            if (pcm.isEmpty()) return@launch
            val fileName = "ailin2_${System.currentTimeMillis()}.wav"
            val ok = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: error("MediaStore insert failed")
                    val tmp = File(cacheDir, fileName)
                    engine.writeStereoWavFile(pcm, tmp)
                    contentResolver.openOutputStream(uri)?.use { out ->
                        tmp.inputStream().use { it.copyTo(out) }
                    }
                    tmp.delete()
                } else {
                    @Suppress("DEPRECATION")
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (!dir.exists()) dir.mkdirs()
                    engine.writeStereoWavFile(pcm, File(dir, fileName))
                }
            }.isSuccess
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    this@MainActivity,
                    if (ok) "فایل صوتی $fileName در Downloads ذخیره شد." else "خطا در ذخیره فایل صوتی.",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    override fun onDestroy() {
        stopSpeaking()
        super.onDestroy()
    }
}

@Composable
private fun AvaMainShell(
    app: AvaApp,
    settings: SettingsState,
    sharedText: String?,
    onConsumeSharedText: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onExportDict: () -> Unit,
    onImportDict: () -> Unit,
    onSpeakText: (String, FaVoice?, onFinished: () -> Unit) -> Job,
    onStopSpeaking: () -> Unit,
    onPasteClipboard: () -> String,
    onSaveWav: (String) -> Unit,
) {
    val c = LocalAvaColors.current
    val scope = rememberCoroutineScope()
    var activeScreen by remember { mutableStateOf(AvaScreen.READER) }
    var menuExpanded by remember { mutableStateOf(false) }
    var isLoaded by remember { mutableStateOf(app.engine.isLoaded) }
    var isSpeaking by remember { mutableStateOf(false) }
    var readerText by remember {
        mutableStateOf("سلام! به آیلین خوش آمدید. تغییر شاخص +۲.۵٪ و -۱.۴٪ و مبلغ ۵۰٬۰۰۰٬۰۰۰ تومان با اتصال Wi-Fi خوانده می‌شود.")
    }

    BackHandler(enabled = activeScreen != AvaScreen.READER) {
        activeScreen = AvaScreen.READER
    }

    LaunchedEffect(Unit) {
        if (!app.engine.isLoaded) {
            withContext(Dispatchers.IO) {
                runCatching { app.engine.ensureLoaded() }
            }
            isLoaded = app.engine.isLoaded
        }
    }

    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank()) {
            readerText = sharedText
            activeScreen = AvaScreen.READER
            onConsumeSharedText()
            isSpeaking = true
            onSpeakText(sharedText, null) { isSpeaking = false }
        }
    }

    Scaffold(
        containerColor = c.bg,
        topBar = {
            Surface(color = c.card) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (activeScreen != AvaScreen.READER) {
                                IconButton(
                                    onClick = { activeScreen = AvaScreen.READER },
                                    modifier = Modifier.semantics { contentDescription = "بازگشت" },
                                ) {
                                    Icon(AvaIcons.ArrowBack, contentDescription = null, tint = c.ink)
                                }
                                Spacer(Modifier.width(4.dp))
                            } else {
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = activeScreen.title,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = c.ink,
                                modifier = Modifier.semantics { heading() },
                            )
                        }

                        if (activeScreen == AvaScreen.READER) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                OutlinedButton(
                                    onClick = onOpenTtsSettings,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, c.accent),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .heightIn(min = 40.dp)
                                        .semantics {
                                            contentDescription = "تنظیم به‌عنوان موتور تبدیل متن به گفتار"
                                        },
                                ) {
                                    Icon(AvaIcons.SettingsVoice, contentDescription = null, tint = c.accent)
                                    Spacer(Modifier.width(4.dp))
                                    Text("تنظیم TTS", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.accent)
                                }

                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        modifier = Modifier.semantics { contentDescription = "گزینه‌های بیشتر" },
                                    ) {
                                        Icon(AvaIcons.MoreVert, contentDescription = null, tint = c.ink)
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false },
                                        containerColor = c.card,
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("ذخیره فایل صوتی (WAV)", fontWeight = FontWeight.Bold, color = c.ink) },
                                            leadingIcon = { Icon(AvaIcons.Save, contentDescription = null, tint = c.accent) },
                                            onClick = {
                                                menuExpanded = false
                                                onSaveWav(readerText)
                                            },
                                        )
                                        HorizontalDivider(color = c.line)
                                        DropdownMenuItem(
                                            text = { Text("تنظیمات", fontWeight = FontWeight.Bold, color = c.ink) },
                                            leadingIcon = { Icon(AvaIcons.Tune, contentDescription = null, tint = c.accent) },
                                            onClick = {
                                                menuExpanded = false
                                                activeScreen = AvaScreen.SETTINGS
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("واژه‌نامه", fontWeight = FontWeight.Bold, color = c.ink) },
                                            leadingIcon = { Icon(AvaIcons.Book, contentDescription = null, tint = c.accent) },
                                            onClick = {
                                                menuExpanded = false
                                                activeScreen = AvaScreen.DICTIONARY
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("درباره آیلین", fontWeight = FontWeight.Bold, color = c.ink) },
                                            leadingIcon = { Icon(AvaIcons.Info, contentDescription = null, tint = c.accent) },
                                            onClick = {
                                                menuExpanded = false
                                                activeScreen = AvaScreen.ABOUT
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = c.line)
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (activeScreen) {
                AvaScreen.READER -> ReaderScreen(
                    text = readerText,
                    onTextChange = { readerText = it },
                    isLoaded = isLoaded,
                    isSpeaking = isSpeaking,
                    selectedVoice = settings.faVoice,
                    onVoiceChange = { v ->
                        app.engine.clearPhraseCache()
                        app.settingsStore.update { it.copy(faVoice = v) }
                    },
                    onPlaySample = {
                        app.engine.clearPhraseCache()
                        isSpeaking = true
                        onSpeakText(settings.faVoice.sampleSentenceFa, settings.faVoice) {
                            isSpeaking = false
                        }
                    },
                    onSpeakOrStop = {
                        if (isSpeaking) {
                            onStopSpeaking()
                            isSpeaking = false
                        } else if (readerText.isNotBlank()) {
                            isSpeaking = true
                            onSpeakText(readerText, null) { isSpeaking = false }
                        }
                    },
                    onPasteFromClipboard = {
                        val clip = onPasteClipboard()
                        if (clip.isNotBlank()) readerText = clip
                    },
                    onClear = {
                        onStopSpeaking()
                        isSpeaking = false
                        readerText = ""
                    },
                )

                AvaScreen.SETTINGS -> VoiceSettingsScreen(
                    settings = settings,
                    onTuningChange = { t -> app.settingsStore.update { it.copy(voiceTuning = t) } },
                    onToggleNumbers = { v -> app.settingsStore.update { it.copy(convertNumbers = v) } },
                    onToggleEmojis = { v -> app.settingsStore.update { it.copy(enableEmojis = v) } },
                    onToggleStudioFilter = { v -> app.settingsStore.update { it.copy(enableStudioFilter = v) } },
                    onToggleKeyboardNames = { v -> app.settingsStore.update { it.copy(enableKeyboardNames = v) } },
                    onToggleCache = { v ->
                        app.settingsStore.update { it.copy(enablePhraseCache = v) }
                        if (!v) app.engine.clearPhraseCache()
                    },
                    onThemeChange = { m -> app.settingsStore.update { it.copy(themeMode = m) } },
                )

                AvaScreen.DICTIONARY -> DictionaryScreen(
                    entries = settings.customDictionary,
                    onAdd = { s, r, n ->
                        app.settingsStore.addDictEntry(s, r, n)
                        app.engine.clearPhraseCache()
                    },
                    onEdit = { oldS, newS, newR, n ->
                        app.settingsStore.updateDictEntry(oldS, newS, newR, n)
                        app.engine.clearPhraseCache()
                    },
                    onDelete = { s ->
                        app.settingsStore.removeDictEntry(s)
                        app.engine.clearPhraseCache()
                    },
                    onExport = onExportDict,
                    onImport = onImportDict,
                    onTestSpeak = { txt ->
                        scope.launch {
                            isSpeaking = true
                            onSpeakText(txt, null) { isSpeaking = false }
                        }
                    },
                )

                AvaScreen.ABOUT -> AboutScreen()
            }
        }
    }
}
