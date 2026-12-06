include(FetchContent)

function(part1_source name folder repo tag digest)
    set(local "${PART1_NATIVE_DIR}/${folder}")
    if(IS_DIRECTORY "${local}")
        set(${name}_src "${local}" PARENT_SCOPE)
        return()
    endif()
    FetchContent_Declare(${name}
        URL "https://github.com/${repo}/archive/refs/tags/${tag}.tar.gz"
        URL_HASH "SHA256=${digest}")
    FetchContent_GetProperties(${name})
    if(NOT ${name}_POPULATED)
        FetchContent_Populate(${name})
    endif()
    set(${name}_src "${${name}_SOURCE_DIR}" PARENT_SCOPE)
endfunction()

part1_source(decoder kaldi-decoder-0.6.0 k2-fsa/kaldi-decoder v0.6.0
    0afe271443fb365efa25b25244143e56c66b977af1b4fcf0c1e37698e666bea0)
part1_source(kaldifst kaldifst-1.9.2 k2-fsa/kaldifst v1.9.2
    8007cfde794f6c5e287d0e5e22753c1cf3503c9b02512fbcd6dc5d75e5b41fa2)
part1_source(openfst openfst-1.8.5-2026-11-21 csukuangfj/openfst v1.8.5-2026-11-21
    9ea090fd9b17cf4edfbc47ab49f0645d1b70eb48cd21047c1897509c379a9ef1)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
foreach(component BIN SCRIPT COMPACT COMPRESS CONST FAR FSTS GRM LINEAR LOOKAHEAD MPDT NGRAM PDT SPECIAL)
    set(HAVE_${component} OFF CACHE BOOL "" FORCE)
endforeach()
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
add_subdirectory("${openfst_src}" part1-openfst EXCLUDE_FROM_ALL)
add_library(maria_speech SHARED speech_part1.cpp "${decoder_src}/kaldi-decoder/csrc/faster-decoder.cc")
target_include_directories(maria_speech PRIVATE "${decoder_src}" "${kaldifst_src}")
target_compile_options(maria_speech PRIVATE $<$<CONFIG:Debug>:-O2>)
target_link_libraries(maria_speech PRIVATE fst android log)
