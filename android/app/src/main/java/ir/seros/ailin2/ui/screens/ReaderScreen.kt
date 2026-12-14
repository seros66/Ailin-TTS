package ir.seros.ailin2.ui.screens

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.seros.ailin2.data.FaVoice
import ir.seros.ailin2.ui.theme.AvaIcons
import ir.seros.ailin2.ui.theme.LocalAvaColors

@Composable
fun ReaderScreen(
    text: String,
    onTextChange: (String) -> Unit,
    isLoaded: Boolean,
    isSpeaking: Boolean,
    selectedVoice: FaVoice,
    onVoiceChange: (FaVoice) -> Unit,
    onPlaySample: () -> Unit,
    onSpeakOrStop: () -> Unit,
    onPasteFromClipboard: () -> Unit,
    onClear: () -> Unit,
) {
    val c = LocalAvaColors.current
    var voiceMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!isLoaded) {
            Text(
                text = "در حال آماده‌سازی موتور...",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = c.muted,
            )
        }

        // Row 1: Accessible single-swipe Voice ComboBox + Play Sample button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    onClick = { voiceMenuExpanded = true },
                    shape = RoundedCornerShape(14.dp),
                    color = c.card,
                    border = BorderStroke(1.5.dp, if (voiceMenuExpanded) c.accent else c.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .semantics(mergeDescendants = true) {
                            role = Role.DropdownList
                            contentDescription = "انتخاب صدا: ${selectedVoice.labelFa}"
                        },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "صدا: ${selectedVoice.labelFa}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.ink,
                        )
                        Icon(
                            imageVector = if (voiceMenuExpanded) AvaIcons.ExpandLess else AvaIcons.ExpandMore,
                            contentDescription = null,
                            tint = c.muted,
                        )
                    }
                }

                DropdownMenu(
                    expanded = voiceMenuExpanded,
                    onDismissRequest = { voiceMenuExpanded = false },
                    containerColor = c.card,
                ) {
                    for (voice in FaVoice.entries) {
                        val isSelected = voice == selectedVoice
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = voice.labelFa,
                                    fontSize = 15.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) c.accent else c.ink,
                                )
                            },
                            trailingIcon = if (isSelected) {
                                { Icon(AvaIcons.Check, contentDescription = null, tint = c.accent) }
                            } else null,
                            onClick = {
                                voiceMenuExpanded = false
                                onVoiceChange(voice)
                            },
                            modifier = Modifier.semantics { selected = isSelected },
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = if (isSpeaking) onSpeakOrStop else onPlaySample,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, if (isSpeaking) c.danger else c.accent),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = c.card,
                    contentColor = if (isSpeaking) c.danger else c.accent,
                ),
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .size(54.dp)
                    .semantics {
                        contentDescription = if (isSpeaking) "توقف پخش نمونه" else "پخش نمونه ${selectedVoice.labelFa}"
                    },
            ) {
                Icon(
                    imageVector = if (isSpeaking) AvaIcons.Stop else AvaIcons.VolumeUp,
                    contentDescription = null,
                )
            }
        }

        // Block 2: Spacious text input with minimal corner paste / clear icons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "متن برای خواندن",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.muted,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onPasteFromClipboard,
                        modifier = Modifier
                            .size(44.dp)
                            .semantics { contentDescription = "چسباندن از حافظه" },
                    ) {
                        Icon(AvaIcons.ContentPaste, contentDescription = null, tint = c.accent)
                    }
                    if (text.isNotEmpty()) {
                        IconButton(
                            onClick = onClear,
                            modifier = Modifier
                                .size(44.dp)
                                .semantics { contentDescription = "پاک کردن متن" },
                        ) {
                            Icon(AvaIcons.Close, contentDescription = null, tint = c.muted)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = {
                    Text(
                        text = "متن فارسی یا انگلیسی را وارد کنید یا بچسبانید...",
                        color = c.muted,
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = c.accent,
                    unfocusedBorderColor = c.line,
                    focusedTextColor = c.ink,
                    unfocusedTextColor = c.ink,
                    focusedContainerColor = c.card,
                    unfocusedContainerColor = c.card,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 120.dp)
                    .semantics { contentDescription = "کادر متن برای خواندن" },
            )
        }

        // Block 3: Large bottom primary CTA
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
    }
}
