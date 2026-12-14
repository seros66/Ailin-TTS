import os
import sys
import unittest

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "nvda-addon", "synthDrivers"))
if ROOT not in sys.path:
    sys.path.insert(0, ROOT)

from _ailin import ava_engine
from _ailin import ava_settings
from _ailin import en_dictionary
from _ailin import en_phonemizer
from _ailin import fa_lexicon
from _ailin import lang_splitter
from _ailin import persian_keyboard
from _ailin import persian_normalizer
from _ailin import persian_phonemes


class TestAilinWindows(unittest.TestCase):
    def test_five_voices_and_clean_branding(self):
        self.assertEqual(len(ava_settings.VOICE_PROFILES), 5)
        labels = [lbl for _, lbl in ava_settings.VOICE_PROFILES]
        self.assertEqual(labels, ["آیلین یک", "آیلین دو", "آیلین سه", "آیلین چهار", "آیلین پنج"])
        for key, _ in ava_settings.VOICE_PROFILES:
            rkey, prof = ava_engine.resolve_voice_profile(key)
            self.assertEqual(rkey, key)
            self.assertIn("fa_voice_id", prof)
            self.assertIn("en_voice_id", prof)

    def test_financial_positive_negative_and_bourse_normalization(self):
        pos = persian_normalizer.normalize("شاخص کل +3.5% و فولاد+۲/۴٪ و BTC-2.5% شد")
        self.assertIn("مثبت سه ممیز پنج درصد", pos)
        self.assertIn("فولاد مثبت دو ممیز چهار درصد", pos)
        self.assertIn("BTC منفی دو ممیز پنج درصد", pos)

        neg = persian_normalizer.normalize("(-1.25%) و \u200e−2.4% و ٪-۳.۵ و 2.5%- و (-0.5)")
        self.assertIn("(منفی یک ممیز بیست و پنج درصد)", neg)
        self.assertIn("منفی دو ممیز چهار درصد", neg)
        self.assertIn("منفی سه ممیز پنج درصد", neg)
        self.assertIn("منفی دو ممیز پنج درصد", neg)
        self.assertIn("(منفی صفر ممیز پنج)", neg)

        signed = persian_normalizer.normalize("سود +1,250,000 زیان -50٬000 تغییر: - 2.5% محدوده ±4% قیمت -$150")
        self.assertIn("مثبت یک میلیون و دویست و پنجاه هزار", signed)
        self.assertIn("منفی پنجاه هزار", signed)
        self.assertIn("منفی دو ممیز پنج درصد", signed)
        self.assertIn("مثبت و منفی چهار درصد", signed)
        self.assertIn("منفی صد و پنجاه دلار", signed)

        safe = persian_normalizer.normalize("سال 1402-1403 و گوشی A-16 و COVID-19")
        self.assertNotIn("منفی", safe)

    def test_mobile_cards_domains_and_diacritics(self):
        norm = persian_normalizer.normalize("+98 912 345 6789 و 09123456789 و کد 005 و مبلغ 50٬000٬000 تومان و user@gmail.com")
        self.assertIn("مثبت نود و هشت", norm)
        self.assertIn("صفر نهصد و دوازده", norm)
        self.assertIn("صفر صفر پنج", norm)
        self.assertIn("پنجاه میلیون تومان", norm)
        self.assertIn("user at gmail dot com", norm)

    def test_fa_lexicon_bourse_fast_path_and_keyboard(self):
        tsv_path = os.path.join(ROOT, "_ailin", "models", "fa", "fa_lexicon.tsv")
        lex = fa_lexicon.FaLexicon(tsv_path)
        calls = []
        words = lex.phonemize_persian_span("بورس فرابورس شاخص مثبت منفی دلار یورو درهم", lambda c: calls.append(c) or "")
        self.assertEqual(calls, [])
        self.assertEqual(len(words), 8)
        self.assertEqual(persian_keyboard.lookup_single_char_repr1("−"), "manfi")
        self.assertEqual(persian_keyboard.lookup_single_char_repr1("±"), "mosbat va manfi")

    def test_english_dictionary_and_mixed_spans(self):
        self.assertGreaterEqual(len(en_dictionary.WORDS), 450)
        for word, ipa in en_dictionary.WORDS.items():
            for raw in ipa.split():
                sym = raw.lstrip("ˈˌ")
                self.assertIn(sym, persian_phonemes.PHONE_SET, f"Invalid symbol {sym} in {word}")
        ep = en_phonemizer.EnglishPhonemizer(espeak_fn=lambda p: "ˈo\u200dʊpən sˈe\u200dɪv dˈo\u200dʊnt" if p == "open save don't" else "tˈɛst")
        res = ep.english_to_words("OPEN SAVE don't Xiaomi 5G USD")
        self.assertEqual(len(res), 6)  # open, save, don't, xiaomi, 5g, usd
        self.assertEqual([p for p, _ in res[4]], ["f", "aɪ", "v", "dʒ", "iː"])
        self.assertEqual([p for p, _ in res[5]], ["j", "uː", "ɛ", "s", "d", "iː"])
        spans = lang_splitter.split_spans("برنامهAndroid و iOSو")
        self.assertTrue(any(lang == "EN" and "Android" in txt for lang, txt in spans))

    def test_live_onnx_synthesis_all_five_voices(self):
        base_dir = os.path.join(ROOT, "_ailin")
        eng = ava_engine.AvaEngine(base_dir)
        try:
            eng.ensure_loaded()
            for key, _ in ava_settings.VOICE_PROFILES:
                pcm = eng.synthesize_chunk_pcm16("شاخص کل +۲.۵٪ است.", fa_voice=key, en_voice=key)
                self.assertGreater(len(pcm), 9600, f"Empty/short PCM for voice {key}")
                # Last 80 ms tail (1920*4 bytes) is clean zero-padding against end clipping
                self.assertEqual(pcm[-1920 * 4 :], b"\x00" * (1920 * 4))

            # Verify unbroken sentence chunking (no 4-5 word pauses inside a normal sentence)
            long_sent = "درود بر شما کاربران عزیز که همیشه با صبر و حوصله ما را در این مسیر همراهی می‌کنید و نظرات ارزشمند خودتان را ارسال می‌فرمایید."
            chunks = persian_normalizer.split_sentences(long_sent, max_chunk_chars=220, first_chunk_max=180)
            self.assertEqual(len(chunks), 1, f"Unexpected mid-sentence split: {chunks}")

            # Verify force_mono emits identical L/R without all-pass comb phase difference
            pcm_mono = eng.synthesize_chunk_pcm16(
                "سلام بر شما.",
                fa_voice="velvet",
                en_voice="velvet",
                append_tail_silence=False,
                force_mono=True,
            )
            self.assertGreater(len(pcm_mono), 4000)
            import struct as _st
            s_lr = _st.unpack(f"<{len(pcm_mono) // 2}h", pcm_mono)
            self.assertEqual(s_lr[0::2], s_lr[1::2])
        finally:
            eng.close()


if __name__ == "__main__":
    unittest.main(verbosity=2)
