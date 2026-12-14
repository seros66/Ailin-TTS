# آیلین تی‌تی‌اس (Ailin TTS) — موتور تبدیل متن به گفتار فارسی و انگلیسی

موتور گفتار عصبی **دوزبانه (فارسی و انگلیسی)، کاملاً آفلاین و متن‌باز** با **۵ صدای متمایز («آیلین یک» تا «آیلین پنج»)** و خروجی استریوی ۲۴ کیلوهرتز برای سه پلتفرم:
- **اندروید (نسخه جامع `arm64-v8a` و `armeabi-v7a`):** فایل `Ailin-1.2.0-android.apk` (اندروید ۸ به بالا)
- **افزونه اختصاصی NVDA:** بسته `ailin-1.2.0.nvda-addon` برای NVDA نسخه‌های `2024.1` تا `2026.x`
- **ویندوز ۶۴ بیتی (SAPI 5):** نصب‌کننده `Ailin-Sapi5-Setup.exe` (سازگار با نریتور ویندوز ۱۰ و ۱۱، JAWS و برنامه‌های ۶۴ بیتی SAPI 5)

**طراحی، پیاده‌سازی و توسعه:** سیروس شکاری (seros shekari)  
**کانال تلگرام:** [@BartarinhaB](https://t.me/BartarinhaB)  
**صفحه گیت‌هاب:** [https://github.com/seros66/Ailin-TTS](https://github.com/seros66/Ailin-TTS)  
**فروشگاه اپلیکیشن دسترس‌پذیر:** [Git Store](https://github.com/seros66/GitStore)

---

## تغییرات و قابلیت‌های جدید در نسخه `v1.2.0`

- **پنج صدای یکپارچه فارسی و انگلیسی («آیلین یک» تا «آیلین پنج»):**
  - پشتیبانی از هر ۵ صدا در اندروید، افزونه NVDA و SAPI 5 ویندوز، با هم‌ترازی یکسان لحن و فرکانس بین گفتار فارسی و انگلیسی روی مدل ۹اسلوتی `tiny-ava-v2.onnx`.
  - اصلاح نام نمایشی محصول در تمام بخش‌های اندروید، NVDA و SAPI 5 به **`آیلین` / `Ailin`** (حذف کامل عنوان قدیمی «آیلین دو» / `Ailin 2` و نام‌های قبلی از متن‌های تست و رابط کاربری).
- **رفع کامل بریده‌شدن پایان جملات (مانند کلمه «است»):**
  - رفع تخلیه‌نشدن بافر سخت‌افزاری `AudioTrack` در اندروید، افزودن ۸۰ میلی‌ثانیه بافر سکوت پایانی در تمام پلتفرم‌ها و اصلاح آستانه‌های گیت و حاشیه پایانی در `C++ DSP`.
- **تلفظ دقیق علائم مالی، بازار بورس و ارقام بانکی:**
  - تشخیص و تلفظ دقیق **`+`، `-`، `−` (یونیکد) و `±`** در درصدها و اعداد مالی (مانند `+3.5%`، `-2.4%`، `٪-۲.۵`، `2.5%-`، `(-1.25%)`، `+$150`، `-$50.25`، `فولاد+۲/۴٪` و `BTC-2.5%`)، همراه با حذف علائم نامرئی جهت‌دهی متن (BiDi) و افزودن واژگان تخصصی بورس به دیکشنری سریع فارسی.
  - پشتیبانی کامل از شماره‌های موبایل و ثابت ایران، کدهای با صفر ابتدایی (`005`)، مبالغ میلیونی و ایمیل/دامنه‌ها.
- **ارتقای دیکشنری انگلیسی (`eSpeak NG 1.52.0` + ۴۸۹ واژه اختصاصی):**
  - تلفظ دقیق کلمات تمام‌بزرگ (مانند `SAVE`، `CANCEL`)، مخفف‌ها و ترکیب‌های حرف و عدد (مانند `5G`، `A16`، `X7`)، آپاستروف میانی (`don't`، `Google's`) و برندها/اپلیکیشن‌ها بدون افت سرعت.
- **بازطراحی رابط کاربری اندروید (کم‌سوایپ و دسترسی‌پذیری سریع):**
  - جایگزینی انتخاب ۵ صدا با **کامبوباکس یک‌لمسی** و دکمه اختصاصی پخش نمونه در صفحه اصلی (بدون پخش خودکار هنگام جابه‌جایی گزینه)، انتقال «ذخیره WAV» به منوی سه‌نقطه بالا، صفحه خطی و تمیز تنظیمات بدون کارت‌های شلوغ، و حذف شماره موبایل تستی از صفحه اصلی.
- **ارتقای SAPI 5 برای نریتور ویندوز ۱۰ و ۱۱:**
  - پشتیبانی کامل از رویدادهای `SPVA_Bookmark` (`SPEI_TTS_BOOKMARK`)، مکث‌های `SPVA_Silence`، پرش جملات (`SPVES_SKIP`)، زبان استاندارد `409;429`، و مدیریت دسترسی بین‌پردازه‌ای (`Security Descriptor`) برای کارکرد روان با `Narrator.exe` در ویندوز ۱۰ و ۱۱.

---

## دانلود از بخش Releases و جزئیات فایل‌ها

آرشیو و نسخه‌های رسمی در [**GitHub Releases**](https://github.com/seros66/Ailin-TTS/releases) قرار دارند:

| پلتفرم | نام فایل در Releases (`v1.2.0`) | معماری / پیش‌نیاز پشتیبانی‌شده |
|---|---|---|
| **اندروید** | `Ailin-1.2.0-android.apk` | **فایل جامع (`arm64-v8a` و `armeabi-v7a`)** — اندروید ۸.۰ به بالا (`API 26+`) |
| **افزونه NVDA** | `ailin-1.2.0.nvda-addon` | **فقط برای NVDA** (`2024.1` تا `2026.x`) — شامل موتورهای x86 و x64 |
| **ویندوز (SAPI 5)** | `Ailin-Sapi5-Setup.exe` | **فقط ویندوز ۶۴ بیتی (`x64`)** — ویندوز ۱۰ و ۱۱ (نریتور، JAWS و SAPI 5) |

---

## شفاف‌سازی قانونی مدل‌ها، کتابخانه‌ها و مجوزها

تمام کدهای اصلی پروژه تحت مجوز **GNU GPL v3.0** منتشر شده‌اند ([`LICENSE`](LICENSE)). برای رعایت کامل قوانین متن‌باز، منبع و مجوز تمام اجزای مورد استفاده (و تغییرات نسخه `v1.2.0`) در [`NOTICE`](NOTICE) و [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) قید شده‌اند:
1. **مدل عصبی `tiny-ava-v2.onnx`:** اثر **مهدی اللهیاری / OncillaAI** تحت مجوز **CC BY 4.0**. در نسخه `v1.2.0` هیچ وزن خارجی جدیدی از شخص ثالث اضافه نشده است؛ اسلات‌های جدید صداهای ۴ و ۵ (`slots 7, 8`) صرفاً از ترکیب برداری خطیِ امبدینگ‌های موجود در خود `tiny-ava-v2.onnx` (`slots 0, 2, 3`) ایجاد شده‌اند.
2. **مدل G2P فارسی `persian-g2p-tiny` (`g2p_encoder.onnx`, `g2p_decoder.onnx`):** تحت مجوز **MIT**.
3. **موتور `eSpeak NG 1.52.0` و جداول اولیه فارسی (`fa_list`, `fa_emoji` اثر شادیار خدایاری):** تحت مجوز **GNU GPL v3.0** (همراه با واژگان تکمیلی مالی/انگلیسی تالیف سیروس شکاری).
4. **ONNX Runtime 1.22.0 (مایکروسافت):** تحت مجوز **MIT**، **AndroidX / Jetpack Compose / Material 3:** تحت **Apache-2.0**، و **CPython 3.11.9 Embeddable:** تحت **PSF-2.0**.

---

## ساختار مخزن (Repository Layout)

```text
Ailin-TTS/
├── README.md                  # راهنمای کامل فارسی و انگلیسی پروژه
├── LICENSE                    # متن کامل مجوز GNU GPL v3.0
├── NOTICE                     # اعلان حق نشر و منبع‌دهی اجزای ثالث
├── THIRD_PARTY_LICENSES.md    # جدول کامل مجوزهای پروژه و کتابخانه‌ها
├── build_windows.ps1          # اسکریپت بیلد یکپارچه ویندوز (C++ + NVDA + SAPI5)
├── android/                   # پروژه کامل Android (Kotlin + Jetpack Compose + NDK C++/CMake)
├── nvda-addon/                # سورس کامل افزونه آیلین برای NVDA + build_addon.py
├── sapi5/                     # سورس C++ / Python و اسکریپت Inno Setup نسخه ویندوز SAPI 5
├── tests/                     # تست‌های واحد و سنتز زنده ویندوز
└── releases/                  # چک‌سام انتشار (SHA256SUMS.txt؛ فایل‌های نصبی در Releases گیت‌هاب)
```

---

## English Documentation

**Ailin (Ailin TTS)** is an offline bilingual Persian & English neural Text-to-Speech engine developed by **seros shekari (سیروس شکاری)** for **Android**, **NVDA Screen Reader**, and **Windows 64-bit SAPI 5** (Windows 10 & Windows 11 Narrator / JAWS).

### What's New in `v1.2.0`
- **5 Selectable Bilingual Voices (`آیلین یک` – `آیلین پنج`)** across Android, NVDA, and SAPI 5, unified under clean **Ailin / آیلین** branding.
- **No End-of-Sentence Clipping:** Fixed Android `AudioTrack` drain before teardown, expanded C++ end-of-utterance pause/edge guards, and added an 80 ms clean trailing margin.
- **Financial & Bourse Sign Normalization:** Accurate Persian reading of `+`, `-`, `−`, `±`, RTL percentages (`٪-۲.۵`), trailing signs (`2.5%-`), signed `$` currency, BiDi control stripping, and bourse lexicon terms.
- **English Dictionary & Smart Tokenization:** Embedded live **eSpeak NG 1.52.0** backed by a 489-word UI/tech/brand dictionary, ALL-CAPS UI preservation, mixed alphanumeric splitting (`5G`, `A16`), and internal apostrophes.
- **Accessible Low-Swipe Android UI:** Main-screen voice combo box + dedicated sample play button (no auto-play on change), streamlined top menu, flat Settings list, and clean Dictionary/About screens.
- **Windows 11 Narrator Compatibility:** Updated SAPI 5 COM engine with `SPVA_Bookmark` (`SPEI_TTS_BOOKMARK`), `SPVA_Silence`, `SPVES_SKIP`, `Language = 409;429`, and cross-integrity security descriptor for `Narrator.exe`.

### Third-Party & Licensing Notes
- **GPLv3 Source Availability:** Full source code is licensed under **GNU GPL v3.0** (`LICENSE`).
- **Model Attribution (CC BY 4.0):** `tiny-ava-v2.onnx` derives from **tiny-ava** by **Mehdi Allahyari / OncillaAI** (CC BY 4.0); v1.2.0 extends speaker embeddings to 9 slots strictly via mathematical weighted blending of the upstream speakers (zero external proprietary weights added).
- See [`NOTICE`](NOTICE) and [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) for full details (`persian-g2p-tiny` MIT, `eSpeak NG 1.52.0` GPLv3, `ONNX Runtime 1.22.0` MIT, `CPython 3.11.9` PSF-2.0, `AndroidX/Compose` Apache-2.0).
