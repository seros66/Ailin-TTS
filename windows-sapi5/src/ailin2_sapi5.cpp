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

#ifdef _MSC_VER
#pragma comment(lib, "ws2_32.lib")
#pragma comment(lib, "ole32.lib")
#pragma comment(lib, "advapi32.lib")
#endif

// {A2220001-5A91-4E2B-9C10-A22200000001}
static const GUID CLSID_Ailin2Sapi5 = {
    0xA2220001, 0x5A91, 0x4E2B, {0x9C, 0x10, 0xA2, 0x22, 0x00, 0x00, 0x00, 0x01}
};
static const wchar_t* CLSID_STR = L"{A2220001-5A91-4E2B-9C10-A22200000001}";
static const wchar_t* PROGID_STR = L"Ailin2.Sapi5.1";
static const wchar_t* VOICE_TOKEN_PATH = L"SOFTWARE\\Microsoft\\Speech\\Voices\\Tokens\\Ailin2";
static const wchar_t* SERVER_LAUNCH_LOCK = L"Local\\Ailin2SapiServerLaunchLock";
static const wchar_t* SERVER_INSTANCE_MUTEX = L"Local\\Ailin2Sapi5ServerMutex";
static const int ENGINE_PORT = 50556;

static HMODULE g_hModule = nullptr;
static LONG g_cRef = 0;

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
    HANDLE hLock = CreateMutexW(nullptr, FALSE, SERVER_LAUNCH_LOCK);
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
    std::wstring script = root + L"\\ailin2_sapi_server.py";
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
    for (int attempt = 0; attempt < 300; ++attempt) {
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
        if (attempt == 0 || attempt == 100 || attempt == 200) {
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

static bool WritePcmSliced(ISpTTSEngineSite* pSite, const char* data, ULONG len) {
    const ULONG kSliceBytes = 7680; // 80ms at 24kHz 16-bit stereo (4 bytes/frame)
    ULONG offset = 0;
    while (offset < len) {
        if (pSite->GetActions() & SPVES_ABORT) return false;
        ULONG chunk = std::min(kSliceBytes, len - offset);
        chunk &= ~3UL;
        if (chunk == 0) break;
        ULONG written = 0;
        HRESULT hr = pSite->Write(data + offset, chunk, &written);
        if (FAILED(hr)) return false;
        if (pSite->GetActions() & SPVES_ABORT) return false;
        if (written == 0) break;
        offset += written;
    }
    return true;
}

class CAilin2Engine : public ISpTTSEngine, public ISpObjectWithToken {
public:
    CAilin2Engine() : m_cRef(1), m_pToken(nullptr) {
        InterlockedIncrement(&g_cRef);
        WSADATA wsa;
        WSAStartup(MAKEWORD(2, 2), &wsa);
    }
    virtual ~CAilin2Engine() {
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
        if (m_pToken) m_pToken->AddRef();
        return S_OK;
    }
    STDMETHODIMP GetObjectToken(ISpObjectToken** ppToken) override {
        if (!ppToken) return E_POINTER;
        *ppToken = m_pToken;
        if (m_pToken) m_pToken->AddRef();
        return m_pToken ? S_OK : S_FALSE;
    }

    STDMETHODIMP GetOutputFormat(const GUID*, const WAVEFORMATEX*,
                                 GUID* pOutputFormatId, WAVEFORMATEX** ppCoMemOutputWaveFormatEx) override {
        if (!pOutputFormatId || !ppCoMemOutputWaveFormatEx) return E_POINTER;
        *pOutputFormatId = SPDFID_WaveFormatEx;
        WAVEFORMATEX* wfx = (WAVEFORMATEX*)CoTaskMemAlloc(sizeof(WAVEFORMATEX));
        if (!wfx) return E_OUTOFMEMORY;
        wfx->wFormatTag = WAVE_FORMAT_PCM;
        wfx->nChannels = 2;
        wfx->nSamplesPerSec = 24000;
        wfx->wBitsPerSample = 16;
        wfx->nBlockAlign = 4;
        wfx->nAvgBytesPerSec = 96000;
        wfx->cbSize = 0;
        *ppCoMemOutputWaveFormatEx = wfx;
        return S_OK;
    }

    STDMETHODIMP Speak(DWORD, REFGUID, const WAVEFORMATEX*,
                       const SPVTEXTFRAG* pTextFragList, ISpTTSEngineSite* pOutputSite) override {
        if (!pTextFragList || !pOutputSite) return E_INVALIDARG;

        struct SpeakSeg {
            std::wstring text;
            bool spell;
        };
        std::vector<SpeakSeg> segs;
        for (const SPVTEXTFRAG* frag = pTextFragList; frag != nullptr; frag = frag->pNext) {
            if ((frag->State.eAction == SPVA_Speak || frag->State.eAction == SPVA_SpellOut) &&
                frag->pTextStart && frag->ulTextLen > 0) {
                bool fragSpell = (frag->State.eAction == SPVA_SpellOut);
                std::wstring piece(frag->pTextStart, frag->ulTextLen);
                if (segs.empty() || segs.back().spell != fragSpell) {
                    segs.push_back({std::move(piece), fragSpell});
                } else {
                    if (!segs.back().text.empty()) segs.back().text += L" ";
                    segs.back().text += piece;
                }
            }
        }
        if (segs.empty()) return S_OK;
        if (pOutputSite->GetActions() & SPVES_ABORT) return S_OK;

        long rate = 0;
        USHORT volume = 100;
        pOutputSite->GetRate(&rate);
        pOutputSite->GetVolume(&volume);

        SOCKET sock = ConnectToEngine(pOutputSite);
        if (sock == INVALID_SOCKET) {
            return (pOutputSite->GetActions() & SPVES_ABORT) ? S_OK : E_FAIL;
        }

        int flag = 1;
        setsockopt(sock, IPPROTO_TCP, TCP_NODELAY, (const char*)&flag, sizeof(flag));

        std::string req;
        if (segs.size() == 1) {
            bool isCharMode = segs[0].spell || (segs[0].text.size() == 1);
            std::string utf8 = WideToUtf8(segs[0].text);
            char header[160];
            snprintf(header, sizeof(header), "{\"rate\":%ld,\"volume\":%u,\"char_mode\":%s,\"text\":\"",
                     rate, (unsigned)volume, isCharMode ? "true" : "false");
            req = std::string(header) + JsonEscape(utf8) + "\"}\n";
        } else {
            char header[128];
            snprintf(header, sizeof(header), "{\"rate\":%ld,\"volume\":%u,\"segments\":[", rate, (unsigned)volume);
            req = header;
            for (size_t i = 0; i < segs.size(); ++i) {
                if (i > 0) req += ",";
                bool segChar = segs[i].spell || (segs[i].text.size() == 1);
                req += "{\"char_mode\":";
                req += (segChar ? "true" : "false");
                req += ",\"text\":\"";
                req += JsonEscape(WideToUtf8(segs[i].text));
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

            if (!WritePcmSliced(pOutputSite, buf.data(), (ULONG)chunkLen)) break;
        }

        if (pOutputSite->GetActions() & SPVES_ABORT) {
            const char cancelByte = 'C';
            send(sock, &cancelByte, 1, 0);
        }
        shutdown(sock, SD_BOTH);
        closesocket(sock);
        return S_OK;
    }

private:
    LONG m_cRef;
    ISpObjectToken* m_pToken;
};

class CAilin2ClassFactory : public IClassFactory {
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
        CAilin2Engine* eng = new CAilin2Engine();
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

static CAilin2ClassFactory g_factory;

extern "C" BOOL WINAPI DllMain(HINSTANCE hinstDLL, DWORD fdwReason, LPVOID) {
    if (fdwReason == DLL_PROCESS_ATTACH) {
        g_hModule = hinstDLL;
        DisableThreadLibraryCalls(hinstDLL);
    }
    return TRUE;
}

STDAPI DllCanUnloadNow() { return (g_cRef == 0) ? S_OK : S_FALSE; }

STDAPI DllGetClassObject(REFCLSID rclsid, REFIID riid, void** ppv) {
    if (rclsid != CLSID_Ailin2Sapi5) return CLASS_E_CLASSNOTAVAILABLE;
    return g_factory.QueryInterface(riid, ppv);
}

static bool SetRegStr(HKEY root, const wchar_t* subkey, const wchar_t* name, const wchar_t* val) {
    HKEY hKey = nullptr;
    if (RegCreateKeyExW(root, subkey, 0, nullptr, 0, KEY_WRITE, nullptr, &hKey, nullptr) != ERROR_SUCCESS)
        return false;
    RegSetValueExW(hKey, name, 0, REG_SZ, (const BYTE*)val, (DWORD)((wcslen(val) + 1) * sizeof(wchar_t)));
    RegCloseKey(hKey);
    return true;
}

STDAPI DllRegisterServer() {
    wchar_t dllPath[MAX_PATH] = {0};
    GetModuleFileNameW(g_hModule, dllPath, MAX_PATH);

    std::wstring clsidKey = std::wstring(L"CLSID\\") + CLSID_STR;
    SetRegStr(HKEY_CLASSES_ROOT, clsidKey.c_str(), nullptr, L"Ailin 2 SAPI 5 TTS Engine");
    SetRegStr(HKEY_CLASSES_ROOT, (clsidKey + L"\\InprocServer32").c_str(), nullptr, dllPath);
    SetRegStr(HKEY_CLASSES_ROOT, (clsidKey + L"\\InprocServer32").c_str(), L"ThreadingModel", L"Both");
    SetRegStr(HKEY_CLASSES_ROOT, (clsidKey + L"\\ProgID").c_str(), nullptr, PROGID_STR);

    SetRegStr(HKEY_LOCAL_MACHINE, VOICE_TOKEN_PATH, nullptr, L"Ailin 2 (Persian & English)");
    SetRegStr(HKEY_LOCAL_MACHINE, VOICE_TOKEN_PATH, L"CLSID", CLSID_STR);
    SetRegStr(HKEY_LOCAL_MACHINE, VOICE_TOKEN_PATH, L"409", L"Ailin 2 (Persian & English)");
    SetRegStr(HKEY_LOCAL_MACHINE, VOICE_TOKEN_PATH, L"429", L"آیلین دو (فارسی و انگلیسی)");

    std::wstring attrKey = std::wstring(VOICE_TOKEN_PATH) + L"\\Attributes";
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Name", L"Ailin 2");
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Gender", L"Female");
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Age", L"Adult");
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Language", L"429;409");
    SetRegStr(HKEY_LOCAL_MACHINE, attrKey.c_str(), L"Vendor", L"Ailin 2 TTS");

    return S_OK;
}

STDAPI DllUnregisterServer() {
    std::wstring clsidKey = std::wstring(L"CLSID\\") + CLSID_STR;
    RegDeleteTreeW(HKEY_CLASSES_ROOT, clsidKey.c_str());
    RegDeleteTreeW(HKEY_LOCAL_MACHINE, VOICE_TOKEN_PATH);
    return S_OK;
}
