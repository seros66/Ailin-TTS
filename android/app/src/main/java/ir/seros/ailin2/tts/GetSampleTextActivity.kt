package ir.seros.ailin2.tts

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech

class GetSampleTextActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val result = Intent().apply {
            putExtra(
                TextToSpeech.Engine.EXTRA_SAMPLE_TEXT,
                "سلام، من آیلین هستم؛ صدای دوزبانه فارسی و انگلیسی.",
            )
        }
        setResult(TextToSpeech.LANG_AVAILABLE, result)
        finish()
    }
}
