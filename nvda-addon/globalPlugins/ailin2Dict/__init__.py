"""NVDA Global Plugin providing accessible Settings & Dictionary dialogs for Ailin 2 (آیلین دو)."""

import os
import sys

import globalPluginHandler
import gui
from logHandler import log
import speech
import synthDriverHandler
import ui
import wx

_SYNTH_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", "synthDrivers"))
if _SYNTH_DIR not in sys.path:
    sys.path.insert(0, _SYNTH_DIR)

from _ailin2 import custom_dict  # noqa: E402
from .settings_dialog import Ailin2SettingsDialog  # noqa: E402


class _EntryDialog(wx.Dialog):
    def __init__(self, parent, title, source="", replacement="", note=""):
        super().__init__(parent, title=title, size=(420, 260))
        panel = wx.Panel(self)
        sizer = wx.BoxSizer(wx.VERTICAL)

        sizer.Add(wx.StaticText(panel, label="کلمه اصلی (مثلاً Wi-Fi یا تست):"), 0, wx.ALL, 5)
        self.txt_src = wx.TextCtrl(panel, value=source)
        sizer.Add(self.txt_src, 0, wx.EXPAND | wx.LEFT | wx.RIGHT, 8)

        sizer.Add(wx.StaticText(panel, label="تلفظ جایگزین (مثلاً وای‌فای یا تُست):"), 0, wx.ALL, 5)
        self.txt_dst = wx.TextCtrl(panel, value=replacement)
        sizer.Add(self.txt_dst, 0, wx.EXPAND | wx.LEFT | wx.RIGHT, 8)

        sizer.Add(wx.StaticText(panel, label="توضیح کوتاه (اختیاری):"), 0, wx.ALL, 5)
        self.txt_note = wx.TextCtrl(panel, value=note)
        sizer.Add(self.txt_note, 0, wx.EXPAND | wx.LEFT | wx.RIGHT, 8)

        btn_row = wx.BoxSizer(wx.HORIZONTAL)
        btn_test = wx.Button(panel, label="تست تلفظ")
        btn_ok = wx.Button(panel, wx.ID_OK, label="ذخیره")
        btn_cancel = wx.Button(panel, wx.ID_CANCEL, label="انصراف")
        btn_row.Add(btn_test, 0, wx.RIGHT, 8)
        btn_row.Add(btn_ok, 0, wx.RIGHT, 8)
        btn_row.Add(btn_cancel, 0)
        sizer.Add(btn_row, 0, wx.ALL | wx.ALIGN_RIGHT, 10)

        btn_test.Bind(wx.EVT_BUTTON, self._on_test)
        panel.SetSizer(sizer)
        self.txt_src.SetFocus()

    def _on_test(self, _evt):
        val = self.txt_dst.GetValue().strip()
        if val:
            speech.speakMessage(val)


class Ailin2DictionaryDialog(wx.Dialog):
    def __init__(self, parent):
        super().__init__(parent, title="واژه‌نامه تلفظ آیلین دو (Ailin 2 Dictionary)", size=(600, 440))
        self._entries = custom_dict.load_dictionary()

        panel = wx.Panel(self)
        vbox = wx.BoxSizer(wx.VERTICAL)

        self.list_ctrl = wx.ListCtrl(panel, style=wx.LC_REPORT | wx.LC_SINGLE_SEL)
        self.list_ctrl.InsertColumn(0, "کلمه اصلی", width=180)
        self.list_ctrl.InsertColumn(1, "تلفظ جایگزین", width=200)
        self.list_ctrl.InsertColumn(2, "توضیح", width=170)
        vbox.Add(self.list_ctrl, 1, wx.EXPAND | wx.ALL, 8)

        row1 = wx.BoxSizer(wx.HORIZONTAL)
        for label, handler in [
            ("افزودن...", self._on_add),
            ("ویرایش...", self._on_edit),
            ("حذف", self._on_delete),
            ("تست تلفظ", self._on_test),
        ]:
            b = wx.Button(panel, label=label)
            b.Bind(wx.EVT_BUTTON, handler)
            row1.Add(b, 0, wx.RIGHT, 6)
        vbox.Add(row1, 0, wx.LEFT | wx.RIGHT | wx.BOTTOM, 8)

        row2 = wx.BoxSizer(wx.HORIZONTAL)
        b_imp = wx.Button(panel, label="ورودی (Import JSON/Text)...")
        b_exp = wx.Button(panel, label="خروجی (Export JSON)...")
        b_close = wx.Button(panel, wx.ID_CLOSE, label="بستن")
        b_imp.Bind(wx.EVT_BUTTON, self._on_import)
        b_exp.Bind(wx.EVT_BUTTON, self._on_export)
        b_close.Bind(wx.EVT_BUTTON, lambda _e: self.Close())
        row2.Add(b_imp, 0, wx.RIGHT, 6)
        row2.Add(b_exp, 0, wx.RIGHT, 6)
        row2.AddStretchSpacer()
        row2.Add(b_close, 0)
        vbox.Add(row2, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 8)

        panel.SetSizer(vbox)
        self._refresh()

    def _refresh(self, select_idx=0):
        self.list_ctrl.DeleteAllItems()
        for e in self._entries:
            idx = self.list_ctrl.InsertItem(self.list_ctrl.GetItemCount(), e.source)
            self.list_ctrl.SetItem(idx, 1, e.replacement)
            self.list_ctrl.SetItem(idx, 2, e.note)
        if self._entries:
            idx = max(0, min(select_idx, len(self._entries) - 1))
            self.list_ctrl.Select(idx)
            self.list_ctrl.Focus(idx)

    def _save(self):
        custom_dict.save_dictionary(self._entries)
        synth = synthDriverHandler.getSynth()
        if synth and getattr(synth, "name", "") == "ailin2":
            synth._engine.clear_caches()

    def _selected(self) -> int:
        return self.list_ctrl.GetFirstSelected()

    def _on_add(self, _evt):
        dlg = _EntryDialog(self, "افزودن واژه جدید")
        if dlg.ShowModal() == wx.ID_OK:
            s = dlg.txt_src.GetValue().strip()
            r = dlg.txt_dst.GetValue().strip()
            n = dlg.txt_note.GetValue().strip() or "دلخواه"
            if s and r:
                self._entries = [e for e in self._entries if e.source.lower() != s.lower()]
                self._entries.insert(0, custom_dict.DictEntry(s, r, n))
                self._save()
                self._refresh(0)
        dlg.Destroy()

    def _on_edit(self, _evt):
        idx = self._selected()
        if idx < 0:
            return
        cur = self._entries[idx]
        dlg = _EntryDialog(self, "ویرایش واژه", cur.source, cur.replacement, cur.note)
        if dlg.ShowModal() == wx.ID_OK:
            s = dlg.txt_src.GetValue().strip()
            r = dlg.txt_dst.GetValue().strip()
            n = dlg.txt_note.GetValue().strip() or "دلخواه"
            if s and r:
                self._entries[idx] = custom_dict.DictEntry(s, r, n)
                self._save()
                self._refresh(idx)
        dlg.Destroy()

    def _on_delete(self, _evt):
        idx = self._selected()
        if idx < 0:
            return
        del self._entries[idx]
        self._save()
        self._refresh(max(0, idx - 1))

    def _on_test(self, _evt):
        idx = self._selected()
        if idx >= 0:
            speech.speakMessage(self._entries[idx].replacement)

    def _on_export(self, _evt):
        with wx.FileDialog(
            self,
            "ذخیره فایل واژه‌نامه آیلین دو",
            defaultFile="ailin2-dictionary.json",
            wildcard="JSON files (*.json)|*.json",
            style=wx.FD_SAVE | wx.FD_OVERWRITE_PROMPT,
        ) as fd:
            if fd.ShowModal() == wx.ID_OK:
                with open(fd.GetPath(), "w", encoding="utf-8") as f:
                    f.write(custom_dict.to_pretty_json(self._entries))
                ui.message("واژه‌نامه ذخیره شد.")

    def _on_import(self, _evt):
        with wx.FileDialog(
            self,
            "وارد کردن واژه‌نامه (JSON یا متنی)",
            wildcard="Dictionary files (*.json;*.txt;*.tsv)|*.json;*.txt;*.tsv|All files (*.*)|*.*",
            style=wx.FD_OPEN | wx.FD_FILE_MUST_EXIST,
        ) as fd:
            if fd.ShowModal() == wx.ID_OK:
                with open(fd.GetPath(), "r", encoding="utf-8") as f:
                    imported = custom_dict.parse_flexible(f.read())
                if imported:
                    merged = {e.source.lower(): e for e in self._entries}
                    for e in imported:
                        merged[e.source.lower()] = e
                    self._entries = list(merged.values())
                    self._save()
                    self._refresh(0)
                    ui.message(f"{len(imported)} واژه وارد شد.")


class GlobalPlugin(globalPluginHandler.GlobalPlugin):
    def __init__(self):
        super().__init__()
        self._settings_item = gui.mainFrame.sysTrayIcon.toolsMenu.Append(
            wx.ID_ANY,
            "تنظیمات آیلین دو (Ailin 2 &Settings)...",
            "تنظیم سرعت، زیر و بمی، شکلک‌ها و خواندن عددها در آیلین دو",
        )
        gui.mainFrame.sysTrayIcon.Bind(wx.EVT_MENU, self._on_open_settings, self._settings_item)

        self._menu_item = gui.mainFrame.sysTrayIcon.toolsMenu.Append(
            wx.ID_ANY,
            "واژه‌نامه تلفظ آیلین دو (Ailin 2 &Dictionary)...",
            "مدیریت واژه‌نامه تلفظ فارسی و انگلیسی آیلین دو",
        )
        gui.mainFrame.sysTrayIcon.Bind(wx.EVT_MENU, self._on_open_dict, self._menu_item)

    def _on_open_settings(self, _evt):
        gui.mainFrame.prePopup()
        try:
            dlg = Ailin2SettingsDialog(gui.mainFrame)
            dlg.ShowModal()
            dlg.Destroy()
        except Exception:
            log.error("Failed to open Ailin2SettingsDialog", exc_info=True)
        finally:
            gui.mainFrame.postPopup()

    def _on_open_dict(self, _evt):
        gui.mainFrame.prePopup()
        try:
            dlg = Ailin2DictionaryDialog(gui.mainFrame)
            dlg.ShowModal()
            dlg.Destroy()
        except Exception:
            log.error("Failed to open Ailin2DictionaryDialog", exc_info=True)
        finally:
            gui.mainFrame.postPopup()

    def terminate(self):
        for item in (getattr(self, "_settings_item", None), getattr(self, "_menu_item", None)):
            if item is not None:
                try:
                    gui.mainFrame.sysTrayIcon.toolsMenu.Remove(item)
                except Exception:
                    pass
        super().terminate()
