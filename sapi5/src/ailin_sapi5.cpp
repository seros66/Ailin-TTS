#define WIN32_LEAN_AND_MEAN
#include <winsock2.h>
#include <ws2tcpip.h>
#include <windows.h>
#include <objbase.h>
#include <initguid.h>
#include <sapi.h>
#include "sapiddk_min.h"
#include <algorithm>
#include <string>
#include <vector>
#include <cstdint>
#include <cstdio>
#include <cstdlib>

#ifdef _MSC_VER
#pragma comment(lib, "ws2_32.lib")
#pragma comment(lib, "ole32.lib")
#pragma comment(lib, "advapi32.lib")
#endif

// {A1110001-5A91-4E2B-9C10-A11100000001}
static const GUID CLSID_AilinSapi5 = {
    0xA1110001, 0x5A91, 0x4E2B, {0x9C, 0x10, 0xA1, 0x11, 0x00, 0x00, 0x00, 0x01}
};
static const wchar_t* CLSID_STR = L"{A1110001-5A91-4E2B-9C10-A11100000001}";
static const wchar_t* PROGID_STR = L"Ailin.Sapi5.1";

static const wchar_t* VOICE_TOKENS_BASE = L"SOFTWARE\\Microsoft\\Speech\\Voices\\Tokens\\";
static const wchar_t* SERVER_LAUNCH_LOCK = L"Local\\AilinSapiServerLaunchLock";
static const wchar_t* SERVER_INSTANCE_MUTEX = L"Local\\AilinSapi5ServerMutex";
static const int ENGINE_PORT = 50557;

static HMODULE g_hModule = nullptr;
static LONG g_cRef = 0;

static SECURITY_ATTRIBUTES* InitOpenSecurity(SECURITY_ATTRIBUTES* sa, SECURITY_DESCRIPTOR* sd) {
    if (InitializeSecurityDescriptor(sd, SECURITY_DESCRIPTOR_REVISION) &&
        SetSecurityDescriptorDacl(sd, TRUE, nullptr, FALSE)) {
        sa->nLength = sizeof(SECURITY_ATTRIBUTES);
        sa->lpSecurityDescriptor = sd;
        sa->bInheritHandle = FALSE;
        return sa;
    }
    return nullptr;
}

static std::wstring GetModuleDir() {
    wchar_t path[MAX_PATH] = {0};
    GetModuleFileNameW(g_hModule, path, MAX_PATH);
    std::wstring s(path);
    size_t pos = s.find_last_of(L"\\/");
    return (pos != std::wstring::npos) ? s.substr(0, pos) : L".";
}

static std::string WideToUtf8(const std::wstring& w) {
    if (w.empty()) return "";
    int len = WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int)w.size(), nullptr, 0, nullptr, nullptr);
    std::string out(len, '\0');
    WideCharToMultiByte(CP_UTF8, 0, w.c_str(), (int)w.size(), &out[0], len, nullptr, nullptr);
    return out;
}

static std::string JsonEscape(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 16);
    for (unsigned char c : s) {
        switch (c) {
            case '\"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\b': out += "\\b"; break;
            case '\f': out += "\\f"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out += (char)c;
                }
        }
    }
    return out;
}

static void LaunchEngineServer() {
    SECURITY_ATTRIBUTES sa = {};
    SECURITY_DESCRIPTOR sd = {};
    SECURITY_ATTRIBUTES* pSa = InitOpenSecurity(&sa, &sd);

    HANDLE hLock = CreateMutexW(pSa, FALSE, SERVER_LAUNCH_LOCK);
    if (hLock) {
        WaitForSingleObject(hLock, 2000);
    }

    HANDLE hExisting = OpenMutexW(SYNCHRONIZE, FALSE, SERVER_INSTANCE_MUTEX);
    if (hExisting) {
        CloseHandle(hExisting);
        if (hLock) {
            ReleaseMutex(hLock);
            CloseHandle(hLock);
        }
        return;
    }

    std::wstring dir = GetModuleDir();
    size_t pos = dir.find_last_of(L"\\/");
    std::wstring root = (pos != std::wstring::npos) ? dir.substr(0, pos) : dir;
    std::wstring pyExe = root + L"\\python\\pythonw.exe";
    std::wstring script = root + L"\\ailin_sapi_server.py";
    std::wstring cmd = L"\"" + pyExe + L"\" \"" + script + L"\"";

    STARTUPINFOW si = {sizeof(si)};
    si.dwFlags = STARTF_USESHOWWINDOW;
    si.wShowWindow = SW_HIDE;
    PROCESS_INFORMATION pi = {0};
    std::wstring workDir = root;
    if (CreateProcessW(nullptr, &cmd[0], nullptr, nullptr, FALSE, CREATE_NO_WINDOW, nullptr, workDir.c_str(), &si, &pi)) {
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
    }

    if (hLock) {
        ReleaseMutex(hLock);
        CloseHandle(hLock);
    }
}

static SOCKET ConnectToEngine(ISpTTSEngineSite* pOutputSite) {
    for (int attempt = 0; attempt < 500; ++attempt) {
        if (pOutputSite && (pOutputSite->GetActions() & SPVES_ABORT)) {
            return INVALID_SOCKET;
        }
        SOCKET sock = socket(AF_INET, SOCK_STREAM, IPPROTO_TCP);
        if (sock == INVALID_SOCKET) return INVALID_SOCKET;

        sockaddr_in addr = {0};
        addr.sin_family = AF_INET;
        addr.sin_port = htons(ENGINE_PORT);
        addr.sin_addr.s_addr = htonl(INADDR_LOOPBACK);

        if (connect(sock, (sockaddr*)&addr, sizeof(addr)) == 0) {
            return sock;
        }
        closesocket(sock);
        if (attempt == 0 || attempt == 100 || attempt == 250 || attempt == 400) {
            LaunchEngineServer();
        }
        Sleep(20);
    }
    return INVALID_SOCKET;
}

static bool RecvExactAbortable(SOCKET sock, void* dst, int len, ISpTTSEngineSite* pSite) {
    char* p = static_cast<char*>(dst);
    int total = 0;
    while (total < len) {
        if (pSite->GetActions() & SPVES_ABORT) return false;
        fd_set readfds;
        FD_ZERO(&readfds);
        FD_SET(sock, &readfds);
        timeval tv = {0, 5000};
        int sel = select(0, &readfds, nullptr, nullptr, &tv);
        if (sel == 0) continue;
        if (sel < 0) return false;

        int n = recv(sock, p + total, len - total, 0);
        if (n <= 0) return false;
        total += n;
    }
    return true;
}

static bool WritePcmSliced(ISpTTSEngineSite* pSite, const char* data, ULONG len, ULONG frameBytes, ULONGLONG& totalBytesWritten) {
    const ULONG kSliceBytes = 1920UL * frameBytes; // 80ms at 24kHz 16-bit (2B mono or 4B stereo)
    ULONG offset = 0;
    while (offset < len) {
        if (pSite->GetActions() & SPVES_ABORT) return false;
        ULONG chunk = std::min(kSliceBytes, len - offset);
        chunk &= ~(frameBytes - 1UL);
        if (chunk == 0) break;
        ULONG written = 0;
        HRESULT hr = pSite->Write(data + offset, chunk, &written);
        if (FAILED(hr)) return false;
        totalBytesWritten += written;
        if (pSite->GetActions() & SPVES_ABORT) return false;
        if (written == 0) break;
        offset += written;
    }
    return true;
}

static bool WriteSilenceMs(ISpTTSEngineSite* pSite, ULONG ms, ULONG frameBytes, ULONGLONG& totalBytesWritten) {
    ULONG clamped = std::min<ULONG>(ms, 5000UL);
    if (clamped == 0) return true;
    ULONG totalBytes = clamped * 24UL * frameBytes; // 24 kHz * frameBytes B/ms
    std::vector<char> zeros(std::min<ULONG>(totalBytes, 9600UL * frameBytes), 0);
    while (totalBytes > 0) {
        ULONG step = std::min<ULONG>(totalBytes, static_cast<ULONG>(zeros.size()));
        if (!WritePcmSliced(pSite, zeros.data(), step, frameBytes, totalBytesWritten)) return false;
        totalBytes -= step;
    }
    return true;
}

class CAilinEngine : public ISpTTSEngine, public ISpObjectWithToken {
public:
    CAilinEngine() : m_cRef(1), m_pToken(nullptr), m_voiceProfile("velvet"), m_forceMono(false) {
        InterlockedIncrement(&g_cRef);
        WSADATA wsa;
        WSAStartup(MAKEWORD(2, 2), &wsa);
    }
    virtual ~CAilinEngine() {
        if (m_pToken) m_pToken->Release();
        WSACleanup();
        InterlockedDecrement(&g_cRef);
    }

    STDMETHODIMP QueryInterface(REFIID riid, void** ppv) override {
        if (!ppv) return E_POINTER;
        *ppv = nullptr;
        if (riid == IID_IUnknown || riid == IID_ISpTTSEngine) {
            *ppv = static_cast<ISpTTSEngine*>(this);
        } else if (riid == IID_ISpObjectWithToken) {
            *ppv = static_cast<ISpObjectWithToken*>(this);
        } else {
            return E_NOINTERFACE;
        }
        AddRef();
        return S_OK;
    }
    STDMETHODIMP_(ULONG) AddRef() override { return InterlockedIncrement(&m_cRef); }
    STDMETHODIMP_(ULONG) Release() override {
        LONG c = InterlockedDecrement(&m_cRef);
        if (c == 0) delete this;
        return c;
    }

    STDMETHODIMP SetObjectToken(ISpObjectToken* pToken) override {
        if (m_pToken) m_pToken->Release();
        m_pToken = pToken;
        m_voiceProfile = "velvet";
        if (m_pToken) {
            m_pToken->AddRef();
            wchar_t* pszProfile = nullptr;
            if (SUCCEEDED(m_pToken->GetStringValue(L"VoiceProfile", &pszProfile)) && pszProfile) {
                std::string p = WideToUtf8(pszProfile);
                if (p == "velvet" || p == "classic" || p == "legacy" || p == "ailin4" || p == "ailin5") {
                    m_voiceProfile = p;
                }
                CoTaskMemFree(pszProfile);
            }
        }
        return S_OK;
    }
    STDMETHODIMP GetObjectToken(ISpObjectToken** ppToken) override {
        if (!ppToken) return E_POINTER;
        *ppToken = m_pToken;
        if (m_pToken) m_pToken->AddRef();
        return m_pToken ? S_OK : S_FALSE;
    }

    STDMETHODIMP GetOutputFormat(const GUID* pTargetFmtId, const WAVEFORMATEX* pTargetWaveFormatEx,
                                 GUID* pOutputFormatId, WAVEFORMATEX** ppCoMemOutputWaveFormatEx) override {
        if (!pOutputFormatId || !ppCoMemOutputWaveFormatEx) return E_POINTER;
        bool wantMono = (pTargetFmtId != nullptr && *pTargetFmtId == SPDFID_WaveFormatEx &&
                         pTargetWaveFormatEx != nullptr &&
                         pTargetWaveFormatEx->wFormatTag == WAVE_FORMAT_PCM &&
                         pTargetWaveFormatEx->nChannels == 1);
        m_forceMono = wantMono;
        *pOutputFormatId = SPDFID_WaveFormatEx;
        WAVEFORMATEX* wfx = (WAVEFORMATEX*)CoTaskMemAlloc(sizeof(WAVEFORMATEX));
        if (!wfx) return E_OUTOFMEMORY;
        wfx->wFormatTag = WAVE_FORMAT_PCM;
        wfx->nChannels = wantMono ? 1 : 2;
        wfx->nSamplesPerSec = 24000;
        wfx->wBitsPerSample = 16;
        wfx->nBlockAlign = wantMono ? 2 : 4;
        wfx->nAvgBytesPerSec = wantMono ? 48000 : 96000;
        wfx->cbSize = 0;
        *ppCoMemOutputWaveFormatEx = wfx;
        return S_OK;
    }

    STDMETHODIMP Speak(DWORD, REFGUID rguidFormatId, const WAVEFORMATEX* pWaveFormatEx,
                       const SPVTEXTFRAG* pTextFragList, ISpTTSEngineSite* pOutputSite) override {
        if (!pTextFragList || !pOutputSite) return E_INVALIDARG;
        if (pOutputSite->GetActions() & SPVES_ABORT) return S_OK;

        bool outMono = m_forceMono;
        if (rguidFormatId == SPDFID_WaveFormatEx && pWaveFormatEx != nullptr) {
            outMono = (pWaveFormatEx->nChannels == 1);
        }
        const ULONG frameBytes = outMono ? 2UL : 4UL;

        struct SpeakSeg {
            std::wstring text;
            bool spell;
            long rateAdj;
            long pitchAdj;
            ULONG volume;
        };
        struct ActionItem {
            enum Kind { SPEECH, SILENCE, BOOKMARK } kind;
            std::vector<SpeakSeg> segs;
            ULONG silenceMs = 0;
            std::wstring bookmark;
        };

        std::vector<ActionItem> actions;
        for (const SPVTEXTFRAG* frag = pTextFragList; frag != nullptr; frag = frag->pNext) {
            if (frag->State.eAction == SPVA_Speak || frag->State.eAction == SPVA_SpellOut) {
                if (frag->pTextStart && frag->ulTextLen > 0) {
                    bool fragSpell = (frag->State.eAction == SPVA_SpellOut);
                    long rAdj = frag->State.RateAdj;
                    long pAdj = frag->State.PitchAdj.MiddleAdj;
                    ULONG fVol = std::min<ULONG>(100UL, frag->State.Volume);
                    std::wstring piece(frag->pTextStart, frag->ulTextLen);
                    if (actions.empty() || actions.back().kind != ActionItem::SPEECH) {
                        actions.push_back({ActionItem::SPEECH, {}, 0, L""});
                    }
                    auto& segs = actions.back().segs;
                    if (segs.empty() || segs.back().spell != fragSpell ||
                        segs.back().rateAdj != rAdj || segs.back().pitchAdj != pAdj || segs.back().volume != fVol) {
                        segs.push_back({std::move(piece), fragSpell, rAdj, pAdj, fVol});
                    } else {
                        if (!segs.back().text.empty()) segs.back().text += L" ";
                        segs.back().text += piece;
                    }
                }
            } else if (frag->State.eAction == SPVA_Silence) {
                if (frag->State.SilenceMSecs > 0) {
                    actions.push_back({ActionItem::SILENCE, {}, frag->State.SilenceMSecs, L""});
                }
            } else if (frag->State.eAction == SPVA_Bookmark) {
                if (frag->pTextStart && frag->ulTextLen > 0) {
                    actions.push_back({ActionItem::BOOKMARK, {}, 0, std::wstring(frag->pTextStart, frag->ulTextLen)});
                }
            }
        }
        if (actions.empty()) return S_OK;

        long rate = 0;
        USHORT volume = 100;
        pOutputSite->GetRate(&rate);
        pOutputSite->GetVolume(&volume);

        ULONGLONG totalBytesWritten = 0;

        for (const auto& act : actions) {
            DWORD curActions = pOutputSite->GetActions();
            if (curActions & SPVES_ABORT) return S_OK;
            if (curActions & SPVES_SKIP) {
                SPVSKIPTYPE skipType = SPVST_SENTENCE;
                long numItems = 0;
                pOutputSite->GetSkipInfo(&skipType, &numItems);
                pOutputSite->CompleteSkip(0);
                break;
            }
            if (curActions & SPVES_RATE) {
                pOutputSite->GetRate(&rate);
            }
            if (curActions & SPVES_VOLUME) {
                pOutputSite->GetVolume(&volume);
            }

            if (act.kind == ActionItem::SILENCE) {
                if (!WriteSilenceMs(pOutputSite, act.silenceMs, frameBytes, totalBytesWritten)) break;
                continue;
            }

            if (act.kind == ActionItem::BOOKMARK) {
                SPEVENT ev = {};
                ev.eEventId = SPEI_TTS_BOOKMARK;
                ev.elParamType = SPET_LPARAM_IS_STRING;
                ev.ulStreamNum = 0;
                ev.ullAudioStreamOffset = totalBytesWritten;
                ev.wParam = static_cast<WPARAM>(_wtoi(act.bookmark.c_str()));
                ev.lParam = reinterpret_cast<LPARAM>(act.bookmark.c_str());
                pOutputSite->AddEvents(&ev, 1);
                continue;
            }

            if (act.segs.empty()) continue;

            SOCKET sock = ConnectToEngine(pOutputSite);
            if (sock == INVALID_SOCKET) {
                return (pOutputSite->GetActions() & SPVES_ABORT) ? S_OK : E_FAIL;
            }

            int flag = 1;
            setsockopt(sock, IPPROTO_TCP, TCP_NODELAY, (const char*)&flag, sizeof(flag));

            std::string req;
            if (act.segs.size() == 1) {
                const auto& s0 = act.segs[0];
                bool isCharMode = s0.spell || (s0.text.size() == 1);
                long effRate = std::max(-10L, std::min(10L, rate + s0.rateAdj));
                unsigned effVol = (unsigned)std::min<ULONG>(100UL, ((ULONG)volume * s0.volume) / 100UL);
                std::string utf8 = WideToUtf8(s0.text);
                char header[288];
                snprintf(header, sizeof(header),
                         "{\"voice_profile\":\"%s\",\"rate\":%ld,\"pitch_adj\":%ld,\"volume\":%u,\"mono\":%s,\"char_mode\":%s,\"text\":\"",
                         m_voiceProfile.c_str(), effRate, s0.pitchAdj, effVol,
                         outMono ? "true" : "false", isCharMode ? "true" : "false");
                req = std::string(header) + JsonEscape(utf8) + "\"}\n";
            } else {
                char header[224];
                snprintf(header, sizeof(header),
                         "{\"voice_profile\":\"%s\",\"rate\":%ld,\"volume\":%u,\"mono\":%s,\"segments\":[",
                         m_voiceProfile.c_str(), rate, (unsigned)volume, outMono ? "true" : "false");
                req = header;
                for (size_t i = 0; i < act.segs.size(); ++i) {
                    if (i > 0) req += ",";
                    const auto& si = act.segs[i];
                    bool segChar = si.spell || (si.text.size() == 1);
                    char shdr[128];
                    snprintf(shdr, sizeof(shdr),
                             "{\"char_mode\":%s,\"rate_adj\":%ld,\"pitch_adj\":%ld,\"volume\":%lu,\"text\":\"",
                             segChar ? "true" : "false", si.rateAdj, si.pitchAdj, si.volume);
                    req += shdr;
                    req += JsonEscape(WideToUtf8(si.text));
                    req += "\"}";
                }
                req += "]}\n";
            }

            if (send(sock, req.c_str(), (int)req.size(), 0) == SOCKET_ERROR) {
                closesocket(sock);
                return E_FAIL;
            }

            std::vector<char> buf;
            while (!(pOutputSite->GetActions() & SPVES_ABORT)) {
                uint32_t chunkLen = 0;
                if (!RecvExactAbortable(sock, &chunkLen, 4, pOutputSite)) break;
                if (chunkLen == 0 || chunkLen > 8 * 1024 * 1024) break;

                buf.resize(chunkLen);
                if (!RecvExactAbortable(sock, buf.data(), (int)chunkLen, pOutputSite)) break;

                if (!WritePcmSliced(pOutputSite, buf.data(), (ULONG)chunkLen, frameBytes, totalBytesWritten)) break;
            }

            if (pOutputSite->GetActions() & SPVES_ABORT) {
                const char cancelByte = 'C';
                send(sock, &cancelByte, 1, 0);
            }
            shutdown(sock, SD_BOTH);
            closesocket(sock);
        }
        return S_OK;
    }

private:
    LONG m_cRef;
    ISpObjectToken* m_pToken;
    std::string m_voiceProfile;
    bool m_forceMono;
};

class CAilinClassFactory : public IClassFactory {
public:
    STDMETHODIMP QueryInterface(REFIID riid, void** ppv) override {
        if (!ppv) return E_POINTER;
        *ppv = nullptr;
        if (riid == IID_IUnknown || riid == IID_IClassFactory) {
            *ppv = static_cast<IClassFactory*>(this);
            AddRef();
            return S_OK;
        }
        return E_NOINTERFACE;
    }
    STDMETHODIMP_(ULONG) AddRef() override { return 2; }
    STDMETHODIMP_(ULONG) Release() override { return 1; }
    STDMETHODIMP CreateInstance(IUnknown* pUnkOuter, REFIID riid, void** ppv) override {
        if (pUnkOuter) return CLASS_E_NOAGGREGATION;
        CAilinEngine* eng = new CAilinEngine();
        HRESULT hr = eng->QueryInterface(riid, ppv);
        eng->Release();
        return hr;
    }
    STDMETHODIMP LockServer(BOOL fLock) override {
        if (fLock) InterlockedIncrement(&g_cRef);
        else InterlockedDecrement(&g_cRef);
        return S_OK;
    }
};

static CAilinClassFactory g_factory;

extern "C" BOOL WINAPI DllMain(HINSTANCE hinstDLL, DWORD fdwReason, LPVOID) {
    if (fdwReason == DLL_PROCESS_ATTACH) {
        g_hModule = hinstDLL;
        DisableThreadLibraryCalls(hinstDLL);
    }
    return TRUE;
}

STDAPI DllCanUnloadNow() { return (g_cRef == 0) ? S_OK : S_FALSE; }

STDAPI DllGetClassObject(REFCLSID rclsid, REFIID riid, void** ppv) {
    if (rclsid != CLSID_AilinSapi5) return CLASS_E_CLASSNOTAVAILABLE;
    return g_factory.QueryInterface(riid, ppv);
}

static bool SetRegStr(HKEY root, const wchar_t* subkey, const wchar_t* name, const wchar_t* val) {
    HKEY hKey = nullptr;
    if (RegCreateKeyExW(root, subkey, 0, nullptr, 0, KEY_WRITE | KEY_WOW64_64KEY, nullptr, &hKey, nullptr) != ERROR_SUCCESS)
        return false;
    RegSetValueExW(hKey, name, 0, REG_SZ, (const BYTE*)val, (DWORD)((wcslen(val) + 1) * sizeof(wchar_t)));
    RegCloseKey(hKey);
    return true;
}

static void RegisterAilinVoiceToken(
    const wchar_t* tokenKeyName,
    const wchar_t* enLabel,
    const wchar_t* faLabel,
    const wchar_t* attrName,
    const wchar_t* profileId
) {
    std::wstring tokenPath = std::wstring(VOICE_TOKENS_BASE) + tokenKeyName;
    SetRegStr(HKEY_LOCAL_MACHINE, tokenPath.c_str(), nullptr, enLabel);
    SetRegStr(HKEY_LOCAL_MACHINE, tokenPath.c_str(), L"CLSID", CLSID_STR);
    SetRegStr(HKEY_LOCAL_MACHINE, tokenPath.c_str(), L"409", enLabel);
    SetRegStr(HKEY_LOCAL_MACHINE, tokenPath.c_str(), L"429", faLabel);
    SetRegStr(HKEY_LOCAL_MACHINE, tokenPath.c_str(), L"VoiceProfile", profileId);

    std::wstring attrKey = tokenPath + L"\\Attributes";
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Name", attrName);
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Gender", L"Female");
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Age", L"Adult");
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Language", L"409;429");
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Vendor", L"Ailin TTS");
}

static void CleanupLegacyTokens() {
    const wchar_t* legacyKeys[] = {L"Ailin2", L"AilinClassic", L"AilinOriginal"};
    for (const wchar_t* k : legacyKeys) {
        std::wstring p = std::wstring(VOICE_TOKENS_BASE) + k;
        RegDeleteTreeW(HKEY_LOCAL_MACHINE, p.c_str());
    }
}

STDAPI DllRegisterServer() {
    wchar_t dllPath[MAX_PATH] = {0};
    GetModuleFileNameW(g_hModule, dllPath, MAX_PATH);

    std::wstring clsidKey = std::wstring(L"CLSID\\") + CLSID_STR;
    SetRegStr(HKEY_CLASSES_ROOT, clsidKey.c_str(), nullptr, L"Ailin SAPI 5 TTS Engine");
    SetRegStr(HKEY_CLASSES_ROOT, (clsidKey + L"\\InprocServer32").c_str(), nullptr, dllPath);
    SetRegStr(HKEY_CLASSES_ROOT, (clsidKey + L"\\InprocServer32").c_str(), L"ThreadingModel", L"Both");
    SetRegStr(HKEY_CLASSES_ROOT, (clsidKey + L"\\ProgID").c_str(), nullptr, PROGID_STR);

    CleanupLegacyTokens();

    RegisterAilinVoiceToken(L"Ailin1",      L"Ailin - Voice 1 (Persian & English)", L"آیلین یک (فارسی و انگلیسی)",   L"Ailin Voice 1", L"velvet");
    RegisterAilinVoiceToken(L"Ailin2Voice", L"Ailin - Voice 2 (Persian & English)", L"آیلین دو (فارسی و انگلیسی)",   L"Ailin Voice 2", L"classic");
    RegisterAilinVoiceToken(L"Ailin3Voice", L"Ailin - Voice 3 (Persian & English)", L"آیلین سه (فارسی و انگلیسی)",   L"Ailin Voice 3", L"legacy");
    RegisterAilinVoiceToken(L"Ailin4Voice", L"Ailin - Voice 4 (Persian & English)", L"آیلین چهار (فارسی و انگلیسی)", L"Ailin Voice 4", L"ailin4");
    RegisterAilinVoiceToken(L"Ailin5Voice", L"Ailin - Voice 5 (Persian & English)", L"آیلین پنج (فارسی و انگلیسی)",  L"Ailin Voice 5", L"ailin5");

    return S_OK;
}

STDAPI DllUnregisterServer() {
    std::wstring clsidKey = std::wstring(L"CLSID\\") + CLSID_STR;
    RegDeleteTreeW(HKEY_CLASSES_ROOT, clsidKey.c_str());
    const wchar_t* keys[] = {L"Ailin1", L"Ailin2Voice", L"Ailin3Voice", L"Ailin4Voice", L"Ailin5Voice"};
    for (const wchar_t* k : keys) {
        std::wstring p = std::wstring(VOICE_TOKENS_BASE) + k;
        RegDeleteTreeW(HKEY_LOCAL_MACHINE, p.c_str());
    }
    CleanupLegacyTokens();
    return S_OK;
}
