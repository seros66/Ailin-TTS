package ir.seros.ailin2.tts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ir.seros.ailin2.AvaApp

/**
 * Ensures device-protected model assets and TTS runtime warm cleanly on boot
 * (including Direct Boot lock screen before PIN unlock) so screen readers speak immediately.
 */
class AvaBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val app = context.applicationContext as? AvaApp ?: return
        val pending = goAsync()
        Thread({
            try {
                runCatching { app.engine.ensureLoaded() }
            } finally {
                pending.finish()
            }
        }, "AilinBootWarm").start()
    }
}
