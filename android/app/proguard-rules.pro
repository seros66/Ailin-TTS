-keep class ai.onnxruntime.** { *; }
-dontwarn ai.onnxruntime.**
-keep class ir.seros.ailin2.engine.Ailin2Native { *; }
-keep class ir.seros.ailin2.tts.** { *; }
-keep class ir.seros.ailin2.AvaApp { *; }
-keep class ir.seros.ailin2.MainActivity { *; }
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
