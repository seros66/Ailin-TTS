# آیلین تی‌تی‌اس (Ailin TTS) — موتور تبدیل متن به گفتار فارسی و انگلیسی

موتور گفتار عصبی **دوزبانه (فارسی و انگلیسی)، کاملاً آفلاین و متن‌باز** با صدای **Trio Pro Velvet (اسلات ۴ فارسی و اسلات ۵ انگلیسی)** برای سه پلتفرم:
- **ویندوز ۶۴ بیتی فقط (`Windows x64` — SAPI 5):** نصب‌کننده `Ailin-Sapi5-Setup.exe` (قابل استفاده در نرم‌افزارهای ۶۴ بیتی SAPI 5 مانند JAWS؛ نصب ایمن بدون بستن NVDA)
- **افزونه NVDA (فقط مخصوص NVDA):** بسته `ailin-1.0.0.nvda-addon` با خروجی استریوی ۲۴ کیلوهرتز و واژه‌نامه اختصاصی
- **اندروید (نسخه جامع شامل هر دو معماری `arm64-v8a` و `armeabi-v7a`):** فایل `Ailin-1.0.0-android.apk` برای TalkBack و روخوانی متن (اندروید ۸ به بالا)

**طراحی، پیاده‌سازی و توسعه:** سیروس شکاری (seros shekari)  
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

## دانلود و جزئیات معماری فایل‌ها (بخش GitHub Releases)

فایل‌های آماده نصب در بخش [**Releases**](https://github.com/seros66/Ailin-TTS/releases) قرار دارند:

| پلتفرم | نام فایل در Releases | معماری / پیش‌نیاز پشتیبانی‌شده |
|---|---|---|
| **ویندوز (SAPI 5)** | `Ailin-Sapi5-Setup.exe` | **فقط ویندوز ۶۴ بیتی (`x64`)** — ثبت صدای کلاسیک Desktop SAPI 5 |
| **صفحه‌خوان NVDA** | `ailin-1.0.0.nvda-addon` | **فقط برای NVDA** (نسخه‌های `2024.1` به بالا تا `2026.x`) — شامل موتورهای x86 و x64 |
| **اندروید (TalkBack)** | `Ailin-1.0.0-android.apk` | **یک فایل جامع (Universal APK) شامل هر دو معماری ۶۴ بیتی `arm64-v8a` و ۳۲ بیتی `armeabi-v7a`** (اندروید ۸ به بالا) |

---

## راهنمای انتخاب و استفاده در صفحه‌خوان‌ها (فارسی)

### ۱. افزونه اختصاصی NVDA (`ailin-1.0.0.nvda-addon`) — فقط مخصوص NVDA
این افزونه **فقط برای صفحه‌خوان NVDA** است و در JAWS یا Narrator کار نمی‌کند:
1. فایل `ailin-1.0.0.nvda-addon` را اجرا کنید (یا در NVDA بروید به **NVDA Menu (`Insert + N`) ← Tools ← Manage add-ons ← Install**)، نصب را تایید کرده و NVDA را ریستارت کنید.
2. برای انتخاب صدا، کلید **`Insert + Ctrl + S`** را بزنید (یا از منوی **NVDA ← Preferences ← Settings ← Speech ← Change Synthesizer**) موتور **`Ailin 2 (آیلین دو - فارسی و انگلیسی)`** را انتخاب و `Enter` بزنید.
3. برای تنظیم شکلک‌ها، فیلتر صدا، سرعت و مدیریت واژه‌نامه تلفظ: از منوی **NVDA (`Insert + N`) ← Tools** گزینه‌های **`تنظیمات آیلین دو...`** یا **`واژه‌نامه تلفظ آیلین دو...`** را باز کنید.

### ۲. نسخه ویندوز SAPI 5 ۶۴ بیتی (`Ailin-Sapi5-Setup.exe`)
پس از نصب، موتور با نام **`Ailin 2 (Persian & English)`** (در محیط فارسی: `آیلین دو (فارسی و انگلیسی)`) به عنوان صدای **۶۴ بیتی Desktop SAPI 5** در ویندوز ثبت می‌شود:

* **انتخاب در JAWS (نسخه ۶۴ بیتی):**
  1. کلید **`Insert + J`** را برای منوی JAWS بزنید و بروید به **Options ← Voices ← Voice Adjustment** (یا میانبر **`Insert + Ctrl + S`** برای انتخاب Voice Profile).
  2. در قسمت پروفایل/سینتی‌سایزر گزینه **`SAPI 5`** (یا **Microsoft Speech API (SAPI 5)**) را انتخاب کنید.
  3. در بخش نام صدا (**Person**)، صدای **`Ailin 2 (Persian & English)`** را انتخاب و تنظیمات را ذخیره (`Apply` / `OK`) کنید.
* **انتخاب در NVDA از طریق SAPI 5:**
  * در کل برای NVDA همان **افزونه اختصاصی** (گزینه ۱ بالا) بسیار سریع‌تر، استریو و دارای پنل تنظیمات و واژه‌نامه است.
  * با این حال در **نسخه‌های ۶۴ بیتی NVDA** (مانند NVDA 2026+)، اگر **`Insert + Ctrl + S`** را بزنید و **`Microsoft Speech API version 5 (SAPI 5)`** را انتخاب کنید، از لیست صداها (`Insert + Ctrl + V` یا تنظیمات Speech) می‌توانید صدای **`Ailin 2 (Persian & English)`** را هم برگزینید. *(نکته: در نسخه‌های ۳۲ بیتی قدیمی‌تر NVDA، درایور SAPI 5 فقط صداهای ۳۲ بیتی را می‌بیند؛ بنابراین روی NVDA حتماً از افزونه `ailin-1.0.0.nvda-addon` استفاده کنید.)*
* **نکته مهم درباره Windows Narrator (راوی ویندوز):**
  * راوی ویندوز ۱۰ و ۱۱ (`Win + Ctrl + Enter`) در بخش انتخاب صدا (`Win + Ctrl + N` ← `Choose a voice`) به‌طور پیش‌فرض عمدتاً صداهای جدید **OneCore** ویندوز را فهرست می‌کند، نه صداهای کلاسیک **Desktop SAPI 5**.
  * این بسته صدای کلاسیک **Desktop SAPI 5** را نصب می‌کند؛ بنابراین در پنجره کلاسیک **Speech Properties ویندوز** (`Win + R` ← تایپ `control speech` ← بخش Text to Speech)، در **JAWS** و برنامه‌های SAPI 5 ۶۴ بیتی قابل انتخاب است، اما در تنظیمات جدید OneCore ویندوز برای Narrator به‌صورت پیش‌فرض نمایش داده نمی‌شود. برای کار روزمره روی ویندوز، استفاده از **افزونه NVDA** یا **JAWS با SAPI 5** توصیه می‌شود.

### ۳. نسخه اندروید (`Ailin-1.0.0-android.apk`)
* فایل را روی گوشی نصب کنید (خودش هر دو معماری **۶۴ بیتی `arm64-v8a`** و **۳۲ بیتی `armeabi-v7a`** را دارد).
* در گوشی وارد **Settings ← Accessibility ← Text-to-speech output ← Preferred engine** شوید و موتور **آیلین** را انتخاب کنید تا TalkBack و برنامه‌های کتاب‌خوان از آن استفاده کنند.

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

## English Documentation & Screen Reader Guide

**Ailin (Ailin TTS)** is an offline bilingual Persian & English neural TTS engine developed by **seros shekari**, built for **Windows (64-bit SAPI 5)**, **NVDA Screen Reader**, and **Android (TalkBack)** featuring Voice #5 (*Trio Pro Velvet*: FP32 `tiny-ava-v2.onnx`, slot 4 Persian `-0.3 st` / `1.06` range, slot 5 English `-2.55 st` / `0.86` range), live **eSpeak NG 1.52.0** English G2P, 24 kHz stereo C++ DSP mastering, and accurate banking-number normalization.

### Release Downloads & Supported Architectures

Download installers from [**GitHub Releases**](https://github.com/seros66/Ailin-TTS/releases):

| Platform | Release File | Architecture & Compatibility |
|---|---|---|
| **Windows (SAPI 5)** | `Ailin-Sapi5-Setup.exe` | **64-bit Windows (`x64`) only** — Desktop SAPI 5 voice engine (`Ailin 2 (Persian & English)`) |
| **NVDA Add-on** | `ailin-1.0.0.nvda-addon` | **NVDA only** (`2024.1` through `2026.x`) — includes both x86 and x64 ONNX runtimes |
| **Android (TalkBack)** | `Ailin-1.0.0-android.apk` | **Single Universal APK bundling both 64-bit (`arm64-v8a`) and 32-bit (`armeabi-v7a`)** native libraries (Android 8.0+ / API 26+) |

### How to Select & Use Ailin in Screen Readers

#### 1. NVDA Add-on (`ailin-1.0.0.nvda-addon`) — NVDA Only
The add-on works **exclusively in NVDA** (for JAWS or desktop SAPI 5 apps, use the Windows SAPI 5 installer below):
1. Open `ailin-1.0.0.nvda-addon` (or go to **NVDA Menu (`Insert + N`) -> Tools -> Manage add-ons -> Install**), confirm installation, and restart NVDA.
2. Press **`Insert + Ctrl + S`** (or open **NVDA -> Preferences -> Settings -> Speech -> Change Synthesizer**) and select **`Ailin 2 (آیلین دو - فارسی و انگلیسی)`**.
3. Open **NVDA Menu (`Insert + N`) -> Tools** to access **Ailin Settings** (emojis, studio filter, number conversion) and **Ailin Dictionary** (custom Persian/English pronunciation rules).

#### 2. Windows 64-bit SAPI 5 Installer (`Ailin-Sapi5-Setup.exe`)
This installer registers **`Ailin 2 (Persian & English)`** as a **64-bit Desktop SAPI 5** voice (safe install/upgrade without closing running `nvda.exe`):
- **In JAWS (64-bit):**
  1. Open JAWS (`Insert + J`) -> **Options -> Voices -> Voice Adjustment** (or press **`Insert + Ctrl + S`** to switch Voice Profile).
  2. Select **`SAPI 5`** (**Microsoft Speech API**) as the synthesizer/profile.
  3. Under **Person / Voice Name**, select **`Ailin 2 (Persian & English)`** and save.
- **In NVDA (via SAPI 5):**
  - On **NVDA**, the native add-on (`ailin-1.0.0.nvda-addon`) is strongly recommended because it offers 24 kHz stereo DSP, per-voice settings, and works on both 32-bit and 64-bit NVDA builds.
  - On **64-bit NVDA builds (e.g. NVDA 2026+)**, you can also press **`Insert + Ctrl + S`**, choose **`Microsoft Speech API version 5`**, and pick **`Ailin 2 (Persian & English)`** as the voice. *(Legacy 32-bit NVDA builds enumerate 32-bit SAPI 5 voices only and will not list this x64 SAPI 5 engine — use the NVDA add-on instead.)*
- **Note on Windows Narrator:**
  - Windows 10/11 **Narrator** (`Win + Ctrl + Enter`, settings via `Win + Ctrl + N`) primarily enumerates modern **OneCore** (`Speech_OneCore`) voices in its Settings voice dropdown rather than classic **Desktop SAPI 5** (`Speech`) tokens.
  - Because this package registers a classic **Desktop SAPI 5** voice, it appears in classic **Windows Speech Properties** (`Win + R` -> `control speech`), **JAWS**, and 64-bit SAPI 5 applications, rather than Narrator's OneCore-only voice dropdown. For daily Windows accessibility, use the **NVDA Add-on** or **JAWS with SAPI 5**.

#### 3. Android (`Ailin-1.0.0-android.apk`)
- Install `Ailin-1.0.0-android.apk` (works on both **`arm64-v8a`** and **`armeabi-v7a`** devices).
- Go to **Settings -> Accessibility -> Text-to-speech output -> Preferred engine** and select **Ailin (آیلین)** for TalkBack and Android TTS apps.

### Upstream Attribution & Licenses
- **tiny-ava** (`tiny-ava-v2.onnx` model weights & architecture) by **Mehdi Allahyari / OncillaAI** — Weights under **CC BY 4.0** (attribution retained), reference code under **Apache-2.0**.
- **persian-g2p-tiny** (`g2p_encoder.onnx`, `g2p_decoder.onnx`) — **MIT License**.
- **eSpeak NG 1.52.0** (live `en-us` phonemizer + Persian dictionary & emoji source tables by **Shadyar Khodayari**) — **GNU GPL v3.0**.
- **ONNX Runtime** (Microsoft Corporation) — **MIT License**.
- **Ailin source & distribution** — Licensed under **GNU GPL v3.0** (`LICENSE`). See `NOTICE` and `THIRD_PARTY_LICENSES.md` for details.
