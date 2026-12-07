# آیلین (Ailin TTS)

موتور گفتار عصبی **دوزبانه (فارسی و انگلیسی)، کاملاً آفلاین و متن‌باز** با صدای **Trio Pro Velvet (اسلات ۴ فارسی و اسلات ۵ انگلیسی)** برای سه پلتفرم:
- **ویندوز (SAPI 5 x64)** — نصب‌کننده `Ailin-Sapi5-Setup.exe` بدون بستن NVDA هنگام نصب یا ارتقا
- **افزونه NVDA** — بسته `ailin-1.0.0.nvda-addon` با خروجی استریوی ۲۴ کیلوهرتز و واژه‌نامه اختصاصی
- **اندروید (TalkBack + اپلیکیشن روخوانی)** — فایل `Ailin-1.0.0-android.apk` برای استفاده در TalkBack و روخوانی متن

**طراحی، پیاده‌سازی و توسعه:** سیروس شکاری (**seros shekari**)  
**کانال تلگرام:** [@BartarinhaB](https://t.me/BartarinhaB)  
**صفحه گیت‌هاب:** [https://github.com/seros66/Ailin-TTS](https://github.com/seros66/Ailin-TTS)

---

## ویژگی‌های کلیدی آیلین

- **صدای یکپارچه فارسی و انگلیسی (Voice #5 — Trio Pro Velvet):**
  - فارسی با اسلات ۴ (`-0.3 st`، بازه لحن `1.06`) و انگلیسی با اسلات ۵ (`-2.55 st`، بازه لحن `0.86`) روی مدل **FP32 (`tiny-ava-v2.onnx`)** تا انتهای کلمات انگلیسی با لحن و فرکانس متن فارسی هماهنگ و پیوسته شنیده شود.
- **موتور تلفظ انگلیسی زنده `eSpeak NG 1.52.0`:**
  - روی ویندوز از طریق `ailin2_espeak.dll` و روی اندروید به صورت کتابخانه بومی C/C++ (`libailin2_native.so`) برای تلفظ دقیق واژگان انگلیسی و کلمات تمام‌بزرگ (مانند `SAVE`، `CANCEL`) در کنار حالت هجی و حروف تایپی.
- **پردازش صوتی استودیویی C++ و خروجی استریوی ۲۴ کیلوهرتز:**
  - فیلتر Wiener de-hiss، هم‌ترازی طیف انگلیسی با فارسی، و استریوساز بدون اکو (Zero-Echo All-Pass Stereo).
- **اصلاح جامع اعداد بانکی و مبالغ میلیونی:**
  - خواندن دقیق ارقام با جداکننده انگلیسی (`2,000,000`)، ممیز فارسی (`۵۰٬۰۰۰٬۰۰۰`)، ویرگول فارسی (`۲،۰۰۰،۰۰۰`)، نقطه (`2.000.000`)، اعشار (`50,000,000.05`) و حالت چسبیده به واحد پول (`50,000,000ریال` ← *پنجاه میلیون ریال*).
- **نصب ایمن در ویندوز (SAPI 5) بدون قطع کردن NVDA:**
  - فایل‌های در حال استفاده در رم از طریق Rename-Aside جابه‌جا می‌شوند و هیچ نیازی به بستن صفحه‌خوان `nvda.exe` یا ریستارت اجباری نیست.

---

## ساختار مخزن (Repository Layout)

```text
Ailin-TTS/
├── README.md                  # راهنمای فارسی و انگلیسی پروژه
├── LICENSE                    # متن کامل مجوز GNU GPL v3.0
├── NOTICE                     # اعلان حق نشر و منبع‌دهی اجزای ثالث
├── THIRD_PARTY_LICENSES.md    # جزئیات مجوزهای پروژه و کتابخانه‌ها
├── windows-sapi5/             # سورس C++ / Python و اسکریپت Inno Setup نسخه ویندوز SAPI 5
├── nvda-addon/                # سورس کامل افزونه آیلین برای NVDA + اسکریپت بسته‌بندی
├── android/                   # پروژه کامل Android (Kotlin + Jetpack Compose + NDK C++/CMake)
└── releases/                  # چک‌سام انتشار (بسته‌های آماده نصب در بخش GitHub Releases قرار دارند)
```

---

## نصب سریع از بخش GitHub Releases

فایل‌های آماده نصب در بخش [**Releases**](https://github.com/seros66/Ailin-TTS/releases) قرار دارند:

1. **ویندوز (SAPI 5):** فایل `Ailin-Sapi5-Setup.exe` را اجرا کنید. صدا در تنظیمات Speech ویندوز، NVDA و سایر نرم‌افزارها ظاهر می‌شود.
2. **افزونه NVDA:** فایل `ailin-1.0.0.nvda-addon` را اجرا یا از `NVDA Menu -> Tools -> Manage add-ons` نصب کنید.
3. **اندروید (TalkBack):** فایل `Ailin-1.0.0-android.apk` را نصب کرده و در `Settings -> Accessibility -> Text-to-speech output` موتور **آیلین** را انتخاب کنید.

---

## راهنمای ساخت از سورس (Build from Source)

### 1. افزونه NVDA
```powershell
python nvda-addon/build_addon.py
```

### 2. نسخه اندروید (Android APK + Native C++)
پیش‌نیازها: JDK 17، Android SDK (API 36)، NDK `27.2.12479018` و CMake `3.22.1`.
```powershell
cd android
"sdk.dir=D\:/Android/Sdk" | Out-File -Encoding ascii local.properties
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```
فایل APK در `android/app/build/outputs/apk/release/app-release.apk` تولید می‌شود.

### 3. نسخه ویندوز (SAPI 5 + Inno Setup)
کامپایلر MinGW-w64 (`g++`) برای ساخت DLL/EXEهای C++ و Inno Setup 6 (`ISCC.exe`) برای ساخت نصب‌کننده استفاده می‌شود. سورس‌های بومی در `windows-sapi5/src/` و اسکریپت نصاب در `windows-sapi5/ailin2_sapi5.iss` قرار دارد.

---

## English Summary & Credits

**Ailin (Ailin TTS)** is an offline bilingual Persian & English neural TTS engine developed by **seros shekari (سیروس شکاری)**, built for **Windows (64-bit SAPI 5)**, **NVDA Screen Reader**, and **Android (TalkBack)** with Voice #5 (*Trio Pro Velvet*), live **eSpeak NG 1.52.0** English G2P, 24 kHz stereo C++ DSP mastering, and accurate banking-number normalization.

### Upstream Attribution & Licenses
- **tiny-ava** (`tiny-ava-v2.onnx` model weights & architecture) by **Mehdi Allahyari / OncillaAI** — Weights under **CC BY 4.0** (attribution retained), reference code under **Apache-2.0**.
- **persian-g2p-tiny** (`g2p_encoder.onnx`, `g2p_decoder.onnx`) — **MIT License**.
- **eSpeak NG 1.52.0** (live `en-us` phonemizer + Persian dictionary & emoji source tables by **Shadyar Khodayari**) — **GNU GPL v3.0**.
- **ONNX Runtime** (Microsoft Corporation) — **MIT License**.
- **Ailin source & distribution** — Licensed under **GNU GPL v3.0** (`LICENSE`). See `NOTICE` and `THIRD_PARTY_LICENSES.md` for details.
