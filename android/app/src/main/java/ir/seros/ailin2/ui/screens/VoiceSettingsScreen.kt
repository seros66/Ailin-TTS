package ir.seros.ailin2.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.seros.ailin2.BuildConfig
import ir.seros.ailin2.data.AppThemeMode
import ir.seros.ailin2.data.SettingsState
import ir.seros.ailin2.data.VoiceTuning
import ir.seros.ailin2.ui.theme.AvaIcons
import ir.seros.ailin2.ui.theme.LocalAvaColors
import kotlin.math.abs

@Composable
fun VoiceSettingsScreen(
    settings: SettingsState,
    onTuningChange: (VoiceTuning) -> Unit,
    onToggleNumbers: (Boolean) -> Unit,
    onToggleEmojis: (Boolean) -> Unit,
    onToggleStudioFilter: (Boolean) -> Unit,
    onToggleKeyboardNames: (Boolean) -> Unit,
    onToggleCache: (Boolean) -> Unit,
    onThemeChange: (AppThemeMode) -> Unit,
    onPlaySample: () -> Unit,
) {
    val c = LocalAvaColors.current
    val uriHandler = LocalUriHandler.current
    val presets = listOf(1.0f, 1.5f, 2.0f, 2.5f, 3.0f)
    val tuning = settings.voiceTuning

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Active voice card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = c.card,
            border = BorderStroke(1.5.dp, c.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text("صدای فعال: ${settings.faVoice.labelFa}", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.ink)
                Spacer(Modifier.height(4.dp))
                Text(
                    "صدای دوزبانه اختصاصی فارسی و انگلیسی (مدل سبک ۱۱.۸۹ مگابایتی با تصفیه استودیویی)",
                    fontSize = 12.5.sp,
                    color = c.muted,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onPlaySample,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.2.dp, c.accent),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp),
                ) {
                    Icon(AvaIcons.VolumeUp, contentDescription = null, tint = c.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("تست صدای آیلین (فارسی + انگلیسی)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.accent)
                }
            }
        }

        // Expandable 1: Voice tuning
        ExpandableCard(
            title = "تنظیم صدا (سرعت، گام، لحن، بلندی)",
            subtitle = "سرعت فعلی: ${"%.2f".format(tuning.speed)}×",
            initiallyExpanded = true,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("سرعت", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = c.ink)
                Text("${"%.2f".format(tuning.speed)}×", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = c.accent)
            }
            Slider(
                value = tuning.speed,
                onValueChange = { v -> onTuningChange(tuning.copy(speed = v)) },
                valueRange = 0.65f..3.5f,
                colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (p in presets) {
                    val selected = abs(tuning.speed - p) < 0.06f
                    Button(
                        onClick = { onTuningChange(tuning.copy(speed = p)) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) c.ink else c.soft,
                            contentColor = if (selected) c.card else c.ink,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp),
                    ) {
                        Text("${"%.1f".format(p)}×", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("زیر و بم (Pitch)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.ink)
                val sign = if (tuning.pitchSemitones > 0f) "+" else ""
                Text("$sign${"%.1f".format(tuning.pitchSemitones)} st", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.accent)
            }
            Slider(
                value = tuning.pitchSemitones,
                onValueChange = { v -> onTuningChange(tuning.copy(pitchSemitones = v)) },
                valueRange = -6.0f..6.0f,
                steps = 23,
                colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("رسایی لحن", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.ink)
                Text("${"%.2f".format(tuning.pitchRange)}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.accent)
            }
            Slider(
                value = tuning.pitchRange,
                onValueChange = { v -> onTuningChange(tuning.copy(pitchRange = v)) },
                valueRange = 0.70f..1.40f,
                colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("بلندی صدا (dB)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.ink)
                val gSign = if (tuning.gainDb > 0f) "+" else ""
                Text("$gSign${"%.1f".format(tuning.gainDb)} dB", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.accent)
            }
            Slider(
                value = tuning.gainDb,
                onValueChange = { v -> onTuningChange(tuning.copy(gainDb = v)) },
                valueRange = -6.0f..6.0f,
                steps = 23,
                colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
            )
        }

        // Expandable 2: Speech & studio options
        ExpandableCard(
            title = "امکانات گفتار و شکلک‌ها",
            subtitle = "شکلک‌ها: ${if (settings.enableEmojis) "روشن" else "خاموش"} • اعداد و تصفیه صدا",
            initiallyExpanded = false,
        ) {
            AccessibleToggleRow(
                title = "خواندن شکلک‌ها (ایموجی)",
                subtitle = "تلفظ فارسی ایموجی‌ها و کلیدهای عددی در پیام‌ها",
                checked = settings.enableEmojis,
                onCheckedChange = onToggleEmojis,
            )
            HorizontalDivider(color = c.line)
            AccessibleToggleRow(
                title = "فیلتر تصفیه استودیویی (Wiener + EQ)",
                subtitle = "حذف نویز رادیویی/کاست و هیس",
                checked = settings.enableStudioFilter,
                onCheckedChange = onToggleStudioFilter,
            )
            HorizontalDivider(color = c.line)
            AccessibleToggleRow(
                title = "تبدیل اعداد، ساعت و شماره موبایل",
                subtitle = "خواندن طبیعی شماره تلفن، کارت، درصد و زمان به فارسی",
                checked = settings.convertNumbers,
                onCheckedChange = onToggleNumbers,
            )
            HorizontalDivider(color = c.line)
            AccessibleToggleRow(
                title = "تلفظ حروف کیبورد",
                subtitle = "س/ص/ث، اعراب و نیم‌فاصله",
                checked = settings.enableKeyboardNames,
                onCheckedChange = onToggleKeyboardNames,
            )
            HorizontalDivider(color = c.line)
            AccessibleToggleRow(
                title = "حافظه فوری (Cache)",
                subtitle = "پخش سریع عبارت‌های تکراری",
                checked = settings.enablePhraseCache,
                onCheckedChange = onToggleCache,
            )
        }

        // Expandable 3: Theme selector
        ExpandableCard(
            title = "ظاهر برنامه",
            subtitle = "فعلی: ${settings.themeMode.labelFa}",
            initiallyExpanded = false,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (mode in AppThemeMode.entries) {
                    val selected = settings.themeMode == mode
                    Button(
                        onClick = { onThemeChange(mode) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) c.accent else c.soft,
                            contentColor = if (selected) c.accentInk else c.ink,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp),
                    ) {
                        Text(mode.labelFa, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Expandable 4: Clean accurate About section for Ailin 2
        ExpandableCard(
            title = "درباره آیلین ۲",
            subtitle = "نسخه ${BuildConfig.VERSION_NAME} • سیروس شکاری",
            initiallyExpanded = false,
        ) {
            Text(
                text = "آیلین ۲ (Ailin 2) یک موتور گفتار دوزبانه کاملاً آفلاین برای TalkBack و روخوانی متن با صدای ۵ (Trio Pro Velvet) و خروجی استریوی ۲۴ کیلوهرتز است.",
                fontSize = 13.sp,
                color = c.ink,
            )
            Text(
                text = "تلفظ انگلیسی توسط هسته تعبیه‌شده eSpeak NG 1.52.0 و تلفظ فارسی با G2P عصبی + دیکشنری فارسی پردازش و با فیلتر استودیویی C++ یکدست می‌شوند.",
                fontSize = 12.5.sp,
                color = c.muted,
            )
            Text(
                text = "شناسه بسته: ${BuildConfig.APPLICATION_ID} • نسخه ${BuildConfig.VERSION_NAME}",
                fontSize = 12.sp,
                color = c.muted,
            )
            Text(
                text = "برنامه‌نویس و توسعه‌دهنده آیلین ۲: سیروس شکاری",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = c.ink,
            )
            Button(
                onClick = { runCatching { uriHandler.openUri("https://t.me/BartarinhaB") } },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp),
            ) {
                Text("کانال تلگرام: @BartarinhaB", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
            HorizontalDivider(color = c.line)
            Text(
                text = "مبتنی بر مدل و معماری پایه tiny-ava اثر مهدی اللهیاری / OncillaAI (وزن‌ها CC BY 4.0، کد Apache-2.0)؛ موتور تلفظ انگلیسی و فرهنگ واژگان از eSpeak NG 1.52.0 (مجوز GNU GPL v3.0).",
                fontSize = 11.5.sp,
                color = c.muted,
            )
        }
    }
}

@Composable
private fun AccessibleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val c = LocalAvaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Text(subtitle, fontSize = 11.5.sp, color = c.muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.accentInk,
                checkedTrackColor = c.accent,
            ),
        )
    }
}
