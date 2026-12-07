# Third-Party Components & Licenses

**Ailin (آیلین)** combines original DSP, SAPI 5, NVDA, and Android engineering by **seros shekari (سیروس شکاری)** with the following third-party open-source components:

| Component | Role in Ailin | Author / Upstream | License |
|---|---|---|---|
| **tiny-ava** (`tiny-ava-v2.onnx` weights) | Core bilingual FA/EN neural acoustic + vocoder weights (Voice #5 Trio slots 4 & 5) | Mehdi Allahyari / OncillaAI | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| **tiny-ava** reference code & symbol table | Phoneme vocabulary & token schema | Mehdi Allahyari / OncillaAI | Apache-2.0 |
| **persian-g2p-tiny** (`g2p_encoder.onnx`, `g2p_decoder.onnx`) | Offline Persian ByT5 G2P transformer | Upstream `persian-g2p-tiny` authors | MIT |
| **eSpeak NG 1.52.0** | Live English `en-us` G2P (`ailin2_espeak.dll` / `libailin2_native.so`) + Persian lexicon/emoji source tables (Shadyar Khodayari) | Jonathan Duddington, Reece H. Dunn & contributors | GNU GPL v3.0 |
| **ONNX Runtime** | CPU inference engine (`onnxruntime.dll` / `onnxruntime-android`) | Microsoft Corporation | MIT |
| **CPython 3.11 Embeddable** | Standalone Python runtime for Windows SAPI 5 local server | Python Software Foundation | PSF-2.0 |
| **AndroidX / Jetpack Compose / Material 3** | Accessible Android UI & TalkBack interface | Google / AOSP | Apache-2.0 |

## Compliance Summary

- Full **GNU General Public License v3.0** text is provided in [`LICENSE`](LICENSE).
- Required **CC BY 4.0** attribution to **Mehdi Allahyari / OncillaAI** (`tiny-ava`) and upstream **GPLv3** notices are retained in [`NOTICE`](NOTICE), inside the Windows/NVDA package metadata, and inside the Android **About** screen.
