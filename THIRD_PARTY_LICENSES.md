# Third-Party Components & Licenses

**Ailin (آیلین)** combines original C++ DSP, SAPI 5, NVDA, and Android engineering by **seros shekari (سیروس شکاری)** with the following open-source components and legal notices:

| Component | Role in Ailin | Author / Upstream | License |
|---|---|---|---|
| **tiny-ava** (`tiny-ava-v2.onnx`) | Core bilingual FA/EN neural acoustic + vocoder weights (extended from 7 to 9 speaker slots in v1.2.0 strictly by linear blending of original `tiny-ava-v2` embeddings `0, 2, 3`) | Mehdi Allahyari / OncillaAI | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| **tiny-ava** reference schema | Phoneme vocabulary (`84`-symbol IPA table) & token structure | Mehdi Allahyari / OncillaAI | Apache-2.0 |
| **persian-g2p-tiny** (`g2p_encoder.onnx`, `g2p_decoder.onnx`) | Offline Persian ByT5 G2P transformer | Upstream `persian-g2p-tiny` authors | MIT |
| **eSpeak NG 1.52.0** | Live English `en-us` G2P (`ailin2_espeak.dll` / `libailin2_native.so`) + upstream Persian lexicon & emoji tables (Shadyar Khodayari) | Jonathan Duddington, Reece H. Dunn & contributors | GNU GPL v3.0 |
| **ONNX Runtime 1.22.0** | CPU inference engine (`onnxruntime.dll` / `onnxruntime-android`) | Microsoft Corporation | MIT |
| **CPython 3.11.9 Embeddable** | Standalone Python runtime for Windows SAPI 5 local server | Python Software Foundation | PSF-2.0 |
| **AndroidX / Jetpack Compose / Material 3** | Accessible Android UI | Google / AOSP | Apache-2.0 |
| **Curated Dictionaries & DSP** | 489-entry English UI/tech dictionary, financial/bourse sign normalizer, C++ Wiener/EQ/end-guard DSP | seros shekari | GNU GPL v3.0 |

## Compliance Summary

- Full **GNU General Public License v3.0** text is provided in [`LICENSE`](LICENSE).
- Required **CC BY 4.0** attribution to **Mehdi Allahyari / OncillaAI** (`tiny-ava`) and explicit derivative notice for speaker-embedding blending (`v1.2.0`) are retained in [`NOTICE`](NOTICE), this file, and the Android **About** screen.
- All modified/extended GPLv3 components (`eSpeak NG 1.52.0` integration, `ailin2_dsp.cpp`, NVDA add-on, SAPI5 bridge, Android app) are published in full source form under GPLv3.
