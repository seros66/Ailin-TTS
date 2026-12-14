cmake_minimum_required(VERSION 3.18.1)
project(ailin2_native C CXX)

set(ESPEAK_DIR ${CMAKE_CURRENT_SOURCE_DIR}/espeak)

add_library(ailin2_espeak_static STATIC
    ${ESPEAK_DIR}/ucd-tools/src/case.c
    ${ESPEAK_DIR}/ucd-tools/src/categories.c
    ${ESPEAK_DIR}/ucd-tools/src/ctype.c
    ${ESPEAK_DIR}/ucd-tools/src/proplist.c
    ${ESPEAK_DIR}/ucd-tools/src/scripts.c
    ${ESPEAK_DIR}/ucd-tools/src/tostring.c
    ${ESPEAK_DIR}/libespeak-ng/common.c
    ${ESPEAK_DIR}/libespeak-ng/mnemonics.c
    ${ESPEAK_DIR}/libespeak-ng/error.c
    ${ESPEAK_DIR}/libespeak-ng/ieee80.c
    ${ESPEAK_DIR}/libespeak-ng/compiledata.c
    ${ESPEAK_DIR}/libespeak-ng/compiledict.c
    ${ESPEAK_DIR}/libespeak-ng/dictionary.c
    ${ESPEAK_DIR}/libespeak-ng/encoding.c
    ${ESPEAK_DIR}/libespeak-ng/intonation.c
    ${ESPEAK_DIR}/libespeak-ng/langopts.c
    ${ESPEAK_DIR}/libespeak-ng/numbers.c
    ${ESPEAK_DIR}/libespeak-ng/phoneme.c
    ${ESPEAK_DIR}/libespeak-ng/phonemelist.c
    ${ESPEAK_DIR}/libespeak-ng/readclause.c
    ${ESPEAK_DIR}/libespeak-ng/setlengths.c
    ${ESPEAK_DIR}/libespeak-ng/soundicon.c
    ${ESPEAK_DIR}/libespeak-ng/spect.c
    ${ESPEAK_DIR}/libespeak-ng/ssml.c
    ${ESPEAK_DIR}/libespeak-ng/synthdata.c
    ${ESPEAK_DIR}/libespeak-ng/synthesize.c
    ${ESPEAK_DIR}/libespeak-ng/tr_languages.c
    ${ESPEAK_DIR}/libespeak-ng/translate.c
    ${ESPEAK_DIR}/libespeak-ng/translateword.c
    ${ESPEAK_DIR}/libespeak-ng/voices.c
    ${ESPEAK_DIR}/libespeak-ng/wavegen.c
    ${ESPEAK_DIR}/libespeak-ng/speech.c
    ${ESPEAK_DIR}/libespeak-ng/espeak_api.c
)

target_include_directories(ailin2_espeak_static PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/espeak_compat
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${ESPEAK_DIR}/include
    ${ESPEAK_DIR}/ucd-tools/src/include
)
target_compile_options(ailin2_espeak_static PRIVATE
    -O2 -w -fvisibility=hidden -include ${CMAKE_CURRENT_SOURCE_DIR}/espeak_config.h
)

add_library(ailin2_native SHARED
    ailin2_dsp.cpp
    ailin2_jni.cpp
)
target_include_directories(ailin2_native PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${ESPEAK_DIR}/include
)
target_compile_options(ailin2_native PRIVATE -O2 -std=c++17)
target_link_options(ailin2_native PRIVATE "-Wl,-z,max-page-size=16384")
target_link_libraries(ailin2_native PRIVATE ailin2_espeak_static m log)
