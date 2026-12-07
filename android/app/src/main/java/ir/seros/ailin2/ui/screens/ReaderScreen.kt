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
import ir.seros.ailin2.ui.theme.AvaIcons
import ir.seros.ailin2.ui.theme.LocalAvaColors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ReaderScreen(
    text: String,
    onTextChange: (String) -> Unit,
    isLoaded: Boolean,
    isSpeaking: Boolean,
    activeVoiceLabel: String,
    onOpenTtsSettings: () -> Unit,
    onSpeakOrStop: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onSaveWav: () -> Unit,
    onClear: () -> Unit,
) {
    val c = LocalAvaColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Compact status + TalkBack shortcut
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = c.card,
            border = BorderStroke(1.5.dp, c.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isLoaded) "آماده (آفلاین)" else "در حال آماده‌سازی...",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isLoaded) c.ok else c.muted,
                    )
                    Text(
                        text = "صدا: $activeVoiceLabel • انگلیسی",
                        fontSize = 12.sp,
                        color = c.muted,
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onOpenTtsSettings,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, c.accent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 46.dp)
                        .semantics { contentDescription = "تنظیم آیلین به عنوان موتور TalkBack" },
                ) {
                    Icon(AvaIcons.SettingsVoice, contentDescription = null, tint = c.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("TalkBack", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.accent)
                }
            }
        }

        // Main text field
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            label = { Text("متن برای خواندن") },
            minLines = 5,
            maxLines = 11,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = c.accent,
                unfocusedBorderColor = c.line,
                focusedTextColor = c.ink,
                unfocusedTextColor = c.ink,
                focusedContainerColor = c.card,
                unfocusedContainerColor = c.card,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        // Primary Play / Stop CTA
        Button(
            onClick = onSpeakOrStop,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isSpeaking) c.danger else c.accent,
                contentColor = if (isSpeaking) c.card else c.accentInk,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
        ) {
            Icon(
                imageVector = if (isSpeaking) AvaIcons.Stop else AvaIcons.PlayArrow,
                contentDescription = null,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isSpeaking) "توقف" else "خواندن",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        // Compact actions row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = onPasteFromClipboard,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, c.line),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) {
                Icon(AvaIcons.ContentPaste, contentDescription = null, tint = c.ink)
                Spacer(Modifier.width(4.dp))
                Text("چسباندن", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.ink)
            }
            OutlinedButton(
                onClick = onSaveWav,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, c.line),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp),
            ) {
                Icon(AvaIcons.Save, contentDescription = null, tint = c.ink)
                Spacer(Modifier.width(4.dp))
                Text("ذخیره WAV", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.ink)
            }
            OutlinedButton(
                onClick = onClear,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, c.line),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(0.75f)
                    .heightIn(min = 48.dp),
            ) {
                Icon(AvaIcons.DeleteSweep, contentDescription = null, tint = c.muted)
                Spacer(Modifier.width(4.dp))
                Text("پاک", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = c.muted)
            }
        }

        // Collapsible quick samples
        ExpandableCard(
            title = "نمونه‌های تست",
            subtitle = "متن آماده فارسی، دوزبانه و انگلیسی",
            initiallyExpanded = false,
        ) {
            val samples = listOf(
                "فارسی و اعداد" to "سلام! ساعت ۱۴:۳۰ است و شارژ گوشی ۸۵٪ می‌باشد؛ ژاله با ۳.۵ برابر سرعت می‌خواند.",
                "دوزبانه (FA + EN)" to "نسخه جدید Ava با پشتیبانی از TalkBack و Wi-Fi آماده است.",
                "انگلیسی" to "Hello! Welcome to Ava bilingual offline speech engine.",
            )
            for ((label, sample) in samples) {
                OutlinedButton(
                    onClick = { onTextChange(sample) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, c.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp),
                ) {
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
