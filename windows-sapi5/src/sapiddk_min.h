#pragma once
#include <sapi.h>

#ifndef __ISpTTSEngineSite_INTERFACE_DEFINED__
#define __ISpTTSEngineSite_INTERFACE_DEFINED__

// {9880499B-CCE9-11d2-B503-00C04F797396}
static const IID IID_ISpTTSEngineSite = {
    0x9880499b, 0xcce9, 0x11d2, {0xb5, 0x03, 0x00, 0xc0, 0x4f, 0x79, 0x73, 0x96}
};

// {A74D7C8E-4CC5-4f2f-A6EB-804DEE18500E}
static const IID IID_ISpTTSEngine = {
    0xa74d7c8e, 0x4cc5, 0x4f2f, {0xa6, 0xeb, 0x80, 0x4d, 0xee, 0x18, 0x50, 0x0e}
};

// {C31ADBAE-527F-4ff5-A230-F62BB61FF70C}
extern "C" const GUID SPDFID_WaveFormatEx = {
    0xc31adbae, 0x527f, 0x4ff5, {0xa2, 0x30, 0xf6, 0x2b, 0xb6, 0x1f, 0xf7, 0x0c}
};

#ifndef SPVES_ABORT
#define SPVES_CONTINUE 0
#define SPVES_ABORT    (1L << 0)
#define SPVES_SKIP     (1L << 1)
#define SPVES_RATE     (1L << 2)
#define SPVES_VOLUME   (1L << 3)
#endif

typedef enum SPVSKIPTYPE {
    SPVST_SENTENCE = (1L << 0)
} SPVSKIPTYPE;

typedef struct SPVTEXTFRAG {
    struct SPVTEXTFRAG* pNext;
    SPVSTATE State;
    LPCWSTR pTextStart;
    ULONG ulTextLen;
    ULONG ulTextSrcOffset;
} SPVTEXTFRAG;

MIDL_INTERFACE("9880499B-CCE9-11d2-B503-00C04F797396")
ISpTTSEngineSite : public ISpEventSink {
public:
    virtual DWORD STDMETHODCALLTYPE GetActions(void) = 0;
    virtual HRESULT STDMETHODCALLTYPE Write(const void* pBuff, ULONG cb, ULONG* pcbWritten) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetRate(long* pRateAdjust) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetVolume(USHORT* pusVolume) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetSkipInfo(SPVSKIPTYPE* peType, long* plNumItems) = 0;
    virtual HRESULT STDMETHODCALLTYPE CompleteSkip(long ulNumSkipped) = 0;
};

MIDL_INTERFACE("A74D7C8E-4CC5-4f2f-A6EB-804DEE18500E")
ISpTTSEngine : public IUnknown {
public:
    virtual HRESULT STDMETHODCALLTYPE Speak(
        DWORD dwSpeakFlags,
        REFGUID rguidFormatId,
        const WAVEFORMATEX* pWaveFormatEx,
        const SPVTEXTFRAG* pTextFragList,
        ISpTTSEngineSite* pOutputSite) = 0;
    virtual HRESULT STDMETHODCALLTYPE GetOutputFormat(
        const GUID* pTargetFmtId,
        const WAVEFORMATEX* pTargetWaveFormatEx,
        GUID* pOutputFormatId,
        WAVEFORMATEX** ppCoMemOutputWaveFormatEx) = 0;
};

#endif
