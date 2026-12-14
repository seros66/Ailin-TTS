package ir.seros.ailin2.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.seros.ailin2.BuildConfig
import ir.seros.ailin2.ui.theme.LocalAvaColors

@Composable
fun AboutScreen() {
    val c = LocalAvaColors.current
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = c.card,
            border = BorderStroke(1.5.dp, c.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "آیلین • نسخه ${BuildConfig.VERSION_NAME}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.ink,
                )
                Text(
                    text = "آیلین (Ailin) یک موتور تبدیل متن به گفتار دوزبانه (فارسی و انگلیسی)، کاملاً آفلاین، با پنج صدای متمایز و خروجی استریوی ۲۴ کیلوهرتز است.",
                    fontSize = 13.5.sp,
                    color = c.ink,
                )
                Text(
                    text = "تلفظ انگلیسی توسط هسته تعبیه‌شده eSpeak NG 1.52.0 همراه با واژه‌نامه تخصصی، و تلفظ فارسی با G2P عصبی و فرهنگ واژگان فارسی (با پشتیبانی از اعراب، اعداد، درصدها و علائم مثبت و منفی) پردازش می‌شود.",
                    fontSize = 12.5.sp,
                    color = c.muted,
                )
                HorizontalDivider(color = c.line)
                Text(
                    text = "شناسه بسته: ${BuildConfig.APPLICATION_ID} • نسخه ${BuildConfig.VERSION_NAME}",
                    fontSize = 12.sp,
                    color = c.muted,
                )
                Text(
                    text = "برنامه‌نویس و توسعه‌دهنده آیلین: سیروس شکاری",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = c.ink,
                )
                Button(
                    onClick = { runCatching { uriHandler.openUri("https://t.me/BartarinhaB") } },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text("کانال تلگرام: @BartarinhaB", fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
}
