cmake_minimum_required(VERSION 3.22.1)
project(cardpick_fatfs LANGUAGES C)

add_library(cardpick_fatfs SHARED
    cardpick_fatfs_jni.c
    fatfs/ff.c
    fatfs/ffunicode.c
)

target_include_directories(cardpick_fatfs PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/fatfs
)

target_compile_options(cardpick_fatfs PRIVATE
    -O2
    -Wall
    -Wextra
    -Wno-unused-parameter
    -fno-exceptions
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
)

target_link_options(cardpick_fatfs PRIVATE
    -Wl,--gc-sections
    -Wl,-z,max-page-size=16384
)
