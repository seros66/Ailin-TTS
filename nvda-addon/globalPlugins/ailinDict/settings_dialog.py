"""Accessible General Settings dialog for Ailin (آیلین) in NVDA."""

import wx
import speech
import synthDriverHandler
import ui

from _ailin import ava_settings


class AilinSettingsDialog(wx.Dialog):
    def __init__(self, parent):
        super().__init__(
            parent,
            title="تنظیمات آیلین (Ailin TTS Settings)",
            size=(480, 420),
            style=wx.DEFAULT_DIALOG_STYLE | wx.RESIZE_BORDER,
        )
        self._settings = ava_settings.load_settings()

        panel = wx.Panel(self)
        root = wx.BoxSizer(wx.VERTICAL)

        grid = wx.FlexGridSizer(cols=2, hgap=12, vgap=10)
        grid.AddGrowableCol(1, 1)

        def add_spin(label: str, val: int, lo: int = 0, hi: int = 100):
            lbl = wx.StaticText(panel, label=label)
            ctrl = wx.SpinCtrl(panel, min=lo, max=hi, initial=int(val))
            grid.Add(lbl, 0, wx.ALIGN_CENTER_VERTICAL)
            grid.Add(ctrl, 0, wx.EXPAND)
            return ctrl

        grid.Add(wx.StaticText(panel, label="نوع صدای آیلین:"), 0, wx.ALIGN_CENTER_VERTICAL)
        self.ch_voice = wx.Choice(panel, choices=[lbl for _, lbl in ava_settings.VOICE_PROFILES])
        cur_vp = str(self._settings.get("voice_profile", "velvet"))
        vp_idx = next((i for i, (k, _) in enumerate(ava_settings.VOICE_PROFILES) if k == cur_vp), 0)
        self.ch_voice.SetSelection(vp_idx)
        grid.Add(self.ch_voice, 0, wx.EXPAND)

        self.sp_rate = add_spin("سرعت گفتار (۰ تا ۱۰۰):", self._settings.get("rate", 50))

        self.chk_boost = wx.CheckBox(panel, label="افزایش سرعت فوق‌العاده (Rate Boost)")
        self.chk_boost.SetValue(bool(self._settings.get("rate_boost", False)))
        grid.Add(wx.StaticText(panel, label="حالت سرعت بالا:"), 0, wx.ALIGN_CENTER_VERTICAL)
        grid.Add(self.chk_boost, 0, wx.ALIGN_CENTER_VERTICAL)

        self.sp_pitch = add_spin("زیر و بمی صدا / Pitch (۰ تا ۱۰۰):", self._settings.get("pitch", 50))
        self.sp_inflection = add_spin(
            "نوسان و رسایی لحن / Inflection (۰ تا ۱۰۰):", self._settings.get("inflection", 50)
        )
        self.sp_volume = add_spin("بلندی صدا / Volume (۰ تا ۱۰۰):", self._settings.get("volume", 100))

        self.chk_emojis = wx.CheckBox(panel, label="خواندن شکلک‌ها (ایموجی‌ها)")
        self.chk_emojis.SetValue(bool(self._settings.get("enable_emojis", True)))
        grid.Add(wx.StaticText(panel, label="شکلک‌ها:"), 0, wx.ALIGN_CENTER_VERTICAL)
        grid.Add(self.chk_emojis, 0, wx.ALIGN_CENTER_VERTICAL)

        grid.Add(wx.StaticText(panel, label="نحوه خواندن عددها:"), 0, wx.ALIGN_CENTER_VERTICAL)
        self.ch_numbers = wx.Choice(panel, choices=[lbl for _, lbl in ava_settings.NUMBER_MODES])
        cur_nm = str(self._settings.get("number_mode", "auto"))
        nm_idx = next((i for i, (k, _) in enumerate(ava_settings.NUMBER_MODES) if k == cur_nm), 0)
        self.ch_numbers.SetSelection(nm_idx)
        grid.Add(self.ch_numbers, 0, wx.EXPAND)

        root.Add(grid, 1, wx.EXPAND | wx.ALL, 14)

        btn_test = wx.Button(panel, label="تست صدای دوزبانه آیلین (فارسی و انگلیسی)")
        btn_test.Bind(wx.EVT_BUTTON, self._on_test_bilingual)
        root.Add(btn_test, 0, wx.LEFT | wx.RIGHT | wx.BOTTOM, 14)

        btn_row = wx.BoxSizer(wx.HORIZONTAL)
        btn_reset = wx.Button(panel, label="بازنشانی پیش‌فرض")
        btn_apply = wx.Button(panel, label="اعمال")
        btn_ok = wx.Button(panel, wx.ID_OK, label="ذخیره")
        btn_cancel = wx.Button(panel, wx.ID_CANCEL, label="انصراف")

        btn_reset.Bind(wx.EVT_BUTTON, self._on_reset)
        btn_apply.Bind(wx.EVT_BUTTON, self._on_apply)
        btn_ok.Bind(wx.EVT_BUTTON, self._on_ok)

        btn_row.Add(btn_reset, 0, wx.RIGHT, 6)
        btn_row.AddStretchSpacer()
        btn_row.Add(btn_apply, 0, wx.RIGHT, 6)
        btn_row.Add(btn_ok, 0, wx.RIGHT, 6)
        btn_row.Add(btn_cancel, 0)
        root.Add(btn_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 14)

        panel.SetSizer(root)
        self.ch_voice.SetFocus()

    def _collect_settings(self) -> dict:
        vp_idx = max(0, self.ch_voice.GetSelection())
        nm_idx = max(0, self.ch_numbers.GetSelection())
        return {
            "voice_profile": ava_settings.VOICE_PROFILES[vp_idx][0],
            "rate": self.sp_rate.GetValue(),
            "rate_boost": self.chk_boost.GetValue(),
            "pitch": self.sp_pitch.GetValue(),
            "inflection": self.sp_inflection.GetValue(),
            "volume": self.sp_volume.GetValue(),
            "enable_emojis": self.chk_emojis.GetValue(),
            "number_mode": ava_settings.NUMBER_MODES[nm_idx][0],
        }

    def _apply_to_disk_and_synth(self):
        data = ava_settings.normalize_settings(self._collect_settings())
        ava_settings.save_settings(data)
        self._settings = data
        synth = synthDriverHandler.getSynth()
        if synth and getattr(synth, "name", "") == "ailin" and hasattr(synth, "reload_settings"):
            synth.reload_settings()

    def _on_test_bilingual(self, _evt):
        self._apply_to_disk_and_synth()
        vp = ava_settings.VOICE_PROFILES[max(0, self.ch_voice.GetSelection())][0]
        samples = {
            "velvet": "سلام! صدای آیلین یک برای مطالعه و استفاده روزمره با تغییر شاخص +۲.۵٪ آماده است.",
            "classic": "درود! امروز هوا دلپذیر است و مبلغ ۵۰٬۰۰۰٬۰۰۰ تومان به روشنی خوانده می‌شود.",
            "legacy": "وقت بخیر! چهارشنبه و پنجشنبه با سرعت و شفافیت کامل همراه شما هستم.",
            "ailin4": "خوش آمدید! ویندوز و مرورگر Chrome بدون مکث و کاملاً واضح خوانده می‌شود.",
            "ailin5": "روز خوبی داشته باشید! تلفظ کلمات پرکاربرد و اعداد منفی مثل -۱.۴٪ در این صدا کاملاً یکپارچه است.",
        }
        speech.speakMessage(samples.get(vp, samples["velvet"]))

    def _on_reset(self, _evt):
        defaults = ava_settings.default_settings()
        self.ch_voice.SetSelection(0)
        self.sp_rate.SetValue(int(defaults["rate"]))
        self.chk_boost.SetValue(bool(defaults["rate_boost"]))
        self.sp_pitch.SetValue(int(defaults["pitch"]))
        self.sp_inflection.SetValue(int(defaults["inflection"]))
        self.sp_volume.SetValue(int(defaults["volume"]))
        self.chk_emojis.SetValue(bool(defaults["enable_emojis"]))
        self.ch_numbers.SetSelection(0)
        ui.message("تنظیمات به حالت پیش‌فرض بازگردانده شد.")

    def _on_apply(self, _evt):
        self._apply_to_disk_and_synth()
        ui.message("تنظیمات آیلین اعمال شد.")

    def _on_ok(self, _evt):
        self._apply_to_disk_and_synth()
        self.EndModal(wx.ID_OK)
