cmake_minimum_required(VERSION 3.18)

project(fcitx5-android-plugin-rime VERSION ${VERSION_NAME})

# For reproducible build
add_link_options("LINKER:--hash-style=gnu,--build-id=none")

# prefab dependency
find_package(fcitx5 REQUIRED CONFIG)
get_target_property(FCITX5_CMAKE_MODULES fcitx5::cmake INTERFACE_INCLUDE_DIRECTORIES)
set(CMAKE_MODULE_PATH ${FCITX5_CMAKE_MODULES} ${CMAKE_MODULE_PATH})

find_package(ECM MODULE)
find_package(Fcitx5Core MODULE)
find_package(Fcitx5Module MODULE)

set(Rime_VERSION "1.12.0")
set(Rime_dependencies
        log # glog links to android log
        "${PREBUILT_DIR}/glog/${ANDROID_ABI}/lib/libglog.a"
        "${PREBUILT_DIR}/leveldb/${ANDROID_ABI}/lib/libleveldb.a"
        "${PREBUILT_DIR}/lua/${ANDROID_ABI}/lib/liblua_static.a"
        "${PREBUILT_DIR}/marisa/${ANDROID_ABI}/lib/libmarisa.a"
        "${PREBUILT_DIR}/opencc/${ANDROID_ABI}/lib/libopencc.a"
        "${PREBUILT_DIR}/yaml-cpp/${ANDROID_ABI}/lib/libyaml-cpp.a"
        )

add_library(Rime_static STATIC IMPORTED)
set_target_properties(Rime_static PROPERTIES
        IMPORTED_LOCATION "${PREBUILT_DIR}/librime/${ANDROID_ABI}/lib/librime.a"
        INTERFACE_INCLUDE_DIRECTORIES "${PREBUILT_DIR}/librime/${ANDROID_ABI}/include"
        INTERFACE_LINK_LIBRARIES "${Rime_dependencies}"
        )

# https://github.com/rime/librime/blob/1.9.0/src/rime_api.h#L663
# https://stackoverflow.com/questions/805555/ld-linker-question-the-whole-archive-option
# https://cmake.org/cmake/help/latest/manual/cmake-generator-expressions.7.html#link-features
set(RIME_TARGET $<LINK_LIBRARY:WHOLE_ARCHIVE,Rime_static>)
set(RIME_DATA_DIR "${CMAKE_INSTALL_DATADIR}/rime-data")
add_subdirectory(fcitx5-rime)

install(FILES
        "default.yaml"
        "rime-essay/essay.txt"
        "rime-prelude/key_bindings.yaml"
        "rime-prelude/punctuation.yaml"
        "rime-prelude/symbols.yaml"
        "rime-luna-pinyin/luna_pinyin_fluency.schema.yaml"
        "rime-luna-pinyin/luna_pinyin_simp.schema.yaml"
        "rime-luna-pinyin/luna_pinyin_tw.schema.yaml"
        "rime-luna-pinyin/luna_pinyin.dict.yaml"
        "rime-luna-pinyin/luna_pinyin.schema.yaml"
        "rime-luna-pinyin/luna_quanpin.schema.yaml"
        "rime-luna-pinyin/pinyin.yaml"
        "rime-stroke/stroke.dict.yaml"
        "rime-stroke/stroke.schema.yaml"
        DESTINATION "${FCITX_INSTALL_DATADIR}/rime-data"
        COMPONENT prebuilt-assets
        )

# rime-frost (白霜拼音, GPL-3.0) — bundled dictionary set
install(FILES
        "rime-frost/rime_frost.schema.yaml"
        "rime-frost/rime_frost.dict.yaml"
        "rime-frost/melt_eng.dict.yaml"
        "rime-frost/melt_eng.schema.yaml"
        "rime-frost/melt_eng_algebra.yaml"
        "rime-frost/melt_eng_algebra_common.yaml"
        "rime-frost/custom_phrase.txt"
        "rime-frost/symbols.yaml"
        "rime-frost/symbols_v.yaml"
        "rime-frost/punctuation.yaml"
        "rime-frost/key_bindings.yaml"
        "rime-frost/stroke.dict.yaml"
        "rime-frost/stroke.schema.yaml"
        "rime-frost/zh-moqi.gram"
        DESTINATION "${FCITX_INSTALL_DATADIR}/rime-data"
        COMPONENT prebuilt-assets
        )
file(GLOB RIME_FROST_CN "rime-frost/cn_dicts/*.dict.yaml")
list(FILTER RIME_FROST_CN EXCLUDE REGEX "tencent\\.dict\\.yaml$") # disabled in rime_frost.dict.yaml, saves 11MB
file(GLOB RIME_FROST_CN_CELL "rime-frost/cn_dicts_cell/*.dict.yaml")
file(GLOB RIME_FROST_EN "rime-frost/en_dicts/*.dict.yaml" "rime-frost/en_dicts/*.txt")
install(FILES ${RIME_FROST_CN}
        DESTINATION "${FCITX_INSTALL_DATADIR}/rime-data/cn_dicts"
        COMPONENT prebuilt-assets)
install(FILES ${RIME_FROST_CN_CELL}
        DESTINATION "${FCITX_INSTALL_DATADIR}/rime-data/cn_dicts_cell"
        COMPONENT prebuilt-assets)
install(FILES ${RIME_FROST_EN}
        DESTINATION "${FCITX_INSTALL_DATADIR}/rime-data/en_dicts"
        COMPONENT prebuilt-assets)
install(DIRECTORY "rime-frost/lua"
        DESTINATION "${FCITX_INSTALL_DATADIR}/rime-data"
        COMPONENT prebuilt-assets)
install(DIRECTORY "rime-frost/opencc"
        DESTINATION "${FCITX_INSTALL_DATADIR}/rime-data"
        COMPONENT prebuilt-assets)
