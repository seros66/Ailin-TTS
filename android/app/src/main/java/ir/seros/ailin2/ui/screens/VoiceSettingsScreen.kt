package ir.seros.ailin2.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.seros.ailin2.data.AppThemeMode
import ir.seros.ailin2.data.SettingsState
import ir.seros.ailin2.data.VoiceTuning
import ir.seros.ailin2.ui.theme.AvaIcons
import ir.seros.ailin2.ui.theme.LocalAvaColors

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
) {
    val c = LocalAvaColors.current
    val tuning = settings.voiceTuning

    var sliderSpeed by remember { mutableFloatStateOf(tuning.speed) }
    var sliderPitch by remember { mutableFloatStateOf(tuning.pitchSemitones) }
    var sliderRange by remember { mutableFloatStateOf(tuning.pitchRange) }
    var sliderGain by remember { mutableFloatStateOf(tuning.gainDb) }

    LaunchedEffect(tuning.speed, tuning.pitchSemitones, tuning.pitchRange, tuning.gainDb) {
        sliderSpeed = tuning.speed
        sliderPitch = tuning.pitchSemitones
        sliderRange = tuning.pitchRange
        sliderGain = tuning.gainDb
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsSectionHeader("تنظیمات صدا")

        // Speed with flanking - / + steppers on one clean row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("سرعت گفتار", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
            Text("${"%.2f".format(sliderSpeed)}×", fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = c.accent)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = {
                    val next = (tuning.speed - 0.10f).coerceIn(0.65f, 3.5f)
                    sliderSpeed = next
                    onTuningChange(tuning.copy(speed = next))
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, c.line),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(44.dp)
                    .semantics { contentDescription = "کاهش سرعت" },
            ) {
                Icon(AvaIcons.Remove, contentDescription = null, tint = c.ink)
            }
            Slider(
                value = sliderSpeed,
                onValueChange = { sliderSpeed = it },
                onValueChangeFinished = {
                    onTuningChange(tuning.copy(speed = sliderSpeed.coerceIn(0.65f, 3.5f)))
                },
                valueRange = 0.65f..3.5f,
                colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "سرعت گفتار" },
            )
            OutlinedButton(
                onClick = {
                    val next = (tuning.speed + 0.10f).coerceIn(0.65f, 3.5f)
                    sliderSpeed = next
                    onTuningChange(tuning.copy(speed = next))
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, c.line),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(44.dp)
                    .semantics { contentDescription = "افزایش سرعت" },
            ) {
                Icon(AvaIcons.Add, contentDescription = null, tint = c.ink)
            }
        }

        val pitchSign = if (sliderPitch > 0f) "+" else ""
        SettingSliderRow(
            label = "زیر و بم",
            valueText = "$pitchSign${"%.1f".format(sliderPitch)} st",
            value = sliderPitch,
            onValueChange = { sliderPitch = it },
            onValueChangeFinished = {
                onTuningChange(tuning.copy(pitchSemitones = sliderPitch.coerceIn(-6.0f, 6.0f)))
            },
            valueRange = -6.0f..6.0f,
            steps = 23,
        )

        SettingSliderRow(
            label = "رسایی لحن",
            valueText = "${"%.2f".format(sliderRange)}",
            value = sliderRange,
            onValueChange = { sliderRange = it },
            onValueChangeFinished = {
                onTuningChange(tuning.copy(pitchRange = sliderRange.coerceIn(0.70f, 1.40f)))
            },
            valueRange = 0.70f..1.40f,
            steps = 0,
        )

        val gainSign = if (sliderGain > 0f) "+" else ""
        SettingSliderRow(
            label = "بلندی صدا",
            valueText = "$gainSign${"%.1f".format(sliderGain)} dB",
            value = sliderGain,
            onValueChange = { sliderGain = it },
            onValueChangeFinished = {
                onTuningChange(tuning.copy(gainDb = sliderGain.coerceIn(-6.0f, 6.0f)))
            },
            valueRange = -6.0f..6.0f,
            steps = 23,
        )

        if (tuning != VoiceTuning()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onTuningChange(VoiceTuning()) }) {
                    Text("بازگردانی پیش‌فرض", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.accent)
                }
            }
        }

        HorizontalDivider(color = c.line, modifier = Modifier.padding(vertical = 4.dp))

        SettingsSectionHeader("تنظیمات گفتار")

        SingleLineSwitchRow(
            title = "خواندن شکلک‌ها (ایموجی)",
            checked = settings.enableEmojis,
            onCheckedChange = onToggleEmojis,
        )
        HorizontalDivider(color = c.line)
        SingleLineSwitchRow(
            title = "خواندن اعداد، درصد و مثبت و منفی",
            checked = settings.convertNumbers,
            onCheckedChange = onToggleNumbers,
        )
        HorizontalDivider(color = c.line)
        SingleLineSwitchRow(
            title = "تلفظ حروف کیبورد و اعراب",
            checked = settings.enableKeyboardNames,
            onCheckedChange = onToggleKeyboardNames,
        )
        HorizontalDivider(color = c.line)
        SingleLineSwitchRow(
            title = "فیلتر شفاف‌سازی صدا",
            checked = settings.enableStudioFilter,
            onCheckedChange = onToggleStudioFilter,
        )
        HorizontalDivider(color = c.line)
        SingleLineSwitchRow(
            title = "حافظه فوری (کش)",
            checked = settings.enablePhraseCache,
            onCheckedChange = onToggleCache,
        )

        HorizontalDivider(color = c.line, modifier = Modifier.padding(vertical = 4.dp))

        SettingsSectionHeader("ظاهر برنامه")

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (mode in AppThemeMode.entries) {
                val isSelected = settings.themeMode == mode
                Button(
                    onClick = { onThemeChange(mode) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSelected) c.accent else c.soft,
                        contentColor = if (isSelected) c.accentInk else c.ink,
                    ),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp)
                        .semantics { selected = isSelected },
                ) {
                    Text(mode.labelFa, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.heightIn(min = 12.dp))
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    val c = LocalAvaColors.current
    Text(
        text = title,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = c.accent,
        modifier = Modifier
            .padding(top = 4.dp, bottom = 2.dp)
            .semantics { heading() },
    )
}

@Composable
private fun SettingSliderRow(
    label: String,
    valueText: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
) {
    val c = LocalAvaColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Text(valueText, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = c.accent)
    }
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        steps = steps,
        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent),
        modifier = Modifier.semantics { contentDescription = label },
    )
}

@Composable
private fun SingleLineSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val c = LocalAvaColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            color = c.ink,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.accentInk,
                checkedTrackColor = c.accent,
            ),
        )
    }
}
