# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 DFD (dfdx047)
# Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

# Renut: o renderizador nativo de Direct3D do mgr-nx-deko (reNut + plume, Vulkan), escolhido no arranque com
# swordman_renderer = renut. O Xenia (plugin xenos) continua no mesmo APK e e o padrao. Plano: docs/RENUT_ANDROID.md.
#
# A partir do app/cmake/mgr_renut_gpu.cmake e do gpu.cmake deles, sem o que nao serve no Android:
#  - sem XenosRecomp, dump de shaders nem DXC aqui: tudo isso corre no PC (tools/renut-shaders.sh) e este ficheiro so
#    compila out/renut/shader_cache.cpp e inclui out/renut/host_shaders/*.spirv.h;
#  - sem deko3d, NVK, uam, SPIRV-Cross, LTO (Switch); sem X11; sem a copia propria do ImGui (usa a do SDK, ligada ao
#    libgame.so: uma segunda copia daria simbolos duplicados).
#
# E uma biblioteca OBJECT, de proposito: os hooks substituem as definicoes fracas sub_X do codigo gerado, e os membros
# de um arquivo estatico so sao puxados por simbolos em falta (os hooks nunca entrariam).
#
# Usa: SM_ROOT, REXSDK_ROOT (CMakeLists.txt do app). Define: sm_renut_setup(<alvo> <march>), que cria a biblioteca
# do Renut desse libgame.so (mgr_renut_gpu para o "game", <alvo>_renut_gpu para os outros).

set(SM_MGRNX       "${SM_ROOT}/third_party/mgr-nx-deko")
set(RENUT_APP_DIR  "${SM_MGRNX}/app")
set(RENUT_GPU_DIR  "${RENUT_APP_DIR}/src/renut_engine/gpu")
set(RENUT_XR_DIR   "${RENUT_APP_DIR}/thirdparty/reblue-XenosRecomp")
set(SM_RENUT_OUT   "${SM_ROOT}/out/renut")

if(NOT EXISTS "${RENUT_GPU_DIR}/gpu.cmake")
    message(FATAL_ERROR "Falta o submodulo ${SM_MGRNX}. Corre: git submodule update --init third_party/mgr-nx-deko")
endif()
if(NOT EXISTS "${SM_RENUT_OUT}/shader_cache.cpp" OR NOT EXISTS "${SM_RENUT_OUT}/host_shaders/present_ps.spirv.h")
    message(FATAL_ERROR "Faltam os shaders do Renut em ${SM_RENUT_OUT}. Corre: bash tools/renut-shaders.sh")
endif()
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${SM_RENUT_OUT}/.stamp")

# As alteracoes Android ao submodulo (patches/renut) tem de estar aplicadas.
file(GLOB SM_RENUT_PATCHES "${SM_ROOT}/patches/renut/[0-9][0-9][0-9][0-9]-*.patch")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${SM_RENUT_PATCHES})
execute_process(COMMAND bash "${SM_ROOT}/tools/apply-renut-patches.sh" --check
                RESULT_VARIABLE SM_RENUT_PATCH_MISSING ERROR_VARIABLE SM_RENUT_PATCH_ERROR)
if(SM_RENUT_PATCH_MISSING)
    message(FATAL_ERROR "Patches do Renut por aplicar: ${SM_RENUT_PATCH_ERROR}")
endif()

# plume (Vulkan; o ramo Android ja existe nele: VK_KHR_android_surface).
if(NOT TARGET plume)
    add_subdirectory("${RENUT_APP_DIR}/thirdparty/plume" "${CMAKE_BINARY_DIR}/plume")
endif()

# ZeroFG v1.1.0 (Apache-2.0): optical-flow frame generation (ReallyZero / Zero) on Vulkan 1.3.
if(EXISTS "${SM_ROOT}/third_party/zerofg/CMakeLists.txt")
    if(NOT TARGET zerofg)
        set(ZEROFG_PREBUILT_SHADERS "ON" CACHE STRING "" FORCE)
        set(ZEROFG_VULKAN_HEADERS_DIR "${RENUT_APP_DIR}/thirdparty/plume/contrib/Vulkan-Headers/include" CACHE PATH "" FORCE)
        add_subdirectory("${SM_ROOT}/third_party/zerofg" "${CMAKE_BINARY_DIR}/zerofg")
        set_target_properties(zerofg PROPERTIES POSITION_INDEPENDENT_CODE ON)
    endif()
    set(SM_HAS_ZEROFG_VAL 1)
else()
    set(SM_HAS_ZEROFG_VAL 0)
endif()

# Descompressao do arquivo de shaders: zstd (so o descompressor), smol-v, xxHash, das copias do XenosRecomp.
set(RENUT_ZSTD_LIB_DIR "${RENUT_XR_DIR}/thirdparty/zstd/lib")
file(GLOB renut_zstd_sources "${RENUT_ZSTD_LIB_DIR}/common/*.c" "${RENUT_ZSTD_LIB_DIR}/decompress/*.c")
add_library(renut_zstd STATIC ${renut_zstd_sources})
target_include_directories(renut_zstd PUBLIC "${RENUT_ZSTD_LIB_DIR}")
target_compile_definitions(renut_zstd PRIVATE ZSTD_DISABLE_ASM)

set(RENUT_XXHASH_DIR "${RENUT_XR_DIR}/thirdparty/xxHash")
add_library(renut_xxhash STATIC "${RENUT_XXHASH_DIR}/xxhash.c")
target_include_directories(renut_xxhash PUBLIC "${RENUT_XXHASH_DIR}")

set(RENUT_SMOLV_DIR "${RENUT_XR_DIR}/thirdparty/smol-v/source")
add_library(renut_smolv STATIC "${RENUT_SMOLV_DIR}/smolv.cpp")
target_include_directories(renut_smolv PUBLIC "${RENUT_SMOLV_DIR}")

set_target_properties(renut_zstd renut_xxhash renut_smolv PROPERTIES POSITION_INDEPENDENT_CODE ON)

# O o1heap do SDK chama-se o1heap aqui; o Renut procura rex::o1heap.
if(TARGET o1heap AND NOT TARGET rex::o1heap)
    add_library(rex::o1heap ALIAS o1heap)
endif()

# A biblioteca do Renut para um libgame.so: <nome> com o codigo nessa CPU alvo (um por -march).
function(sm_renut_gpu_lib NAME MARCH)
    add_library(${NAME} OBJECT
        # O dispositivo, o frame e a thread de render.
        "${RENUT_GPU_DIR}/backend/backend.cpp"
        "${RENUT_GPU_DIR}/backend/gpu_profile.cpp"
        "${RENUT_GPU_DIR}/backend/memory_report.cpp"
        "${RENUT_GPU_DIR}/backend/native_window.cpp"
        "${RENUT_GPU_DIR}/backend/present.cpp"
        "${RENUT_GPU_DIR}/backend/queued.cpp"
        "${RENUT_GPU_DIR}/backend/render_thread.cpp"
        "${RENUT_GPU_DIR}/backend/video.cpp"
        # O Direct3D do jogo, nativo, e os seus hooks (sem d3d/hooks/state.cpp, como no deles).
        "${RENUT_GPU_DIR}/d3d/d3d_native_state.cpp"
        "${RENUT_GPU_DIR}/d3d/hooks/device.cpp"
        "${RENUT_GPU_DIR}/d3d/hooks/draw.cpp"
        "${RENUT_GPU_DIR}/d3d/hooks/resource.cpp"
        "${RENUT_GPU_DIR}/d3d/hooks/shader.cpp"
        "${RENUT_GPU_DIR}/guest/callbacks.cpp"
        "${RENUT_GPU_DIR}/guest/command_buffers.cpp"
        "${RENUT_GPU_DIR}/guest/guest_records.cpp"
        "${RENUT_GPU_DIR}/guest/sa2_screen.cpp"
        "${RENUT_GPU_DIR}/overlay/app_integration.cpp"
        "${RENUT_GPU_DIR}/overlay/overlay_drawer.cpp"
        "${RENUT_GPU_DIR}/overlay/overlay_ui.cpp"
        "${RENUT_GPU_DIR}/render/draw.cpp"
        "${RENUT_GPU_DIR}/render/format.cpp"
        "${RENUT_GPU_DIR}/render/graphics_options.cpp"
        "${RENUT_GPU_DIR}/render/pipeline.cpp"
        "${RENUT_GPU_DIR}/render/shader_library.cpp"
        "${RENUT_GPU_DIR}/render/surfaces.cpp"
        "${RENUT_GPU_DIR}/render/texture_layout.cpp"
        "${RENUT_GPU_DIR}/render/textures.cpp"
        "${RENUT_GPU_DIR}/render/upload_ring.cpp"
        "${RENUT_GPU_DIR}/render/vertex_format.cpp"
        # Os do ${NAME}.cmake: escolha, afinacao, verificacoes, ritmo dos frames.
        "${RENUT_GPU_DIR}/banjo_renut_select.cpp"
        "${RENUT_GPU_DIR}/banjo_renut_tuning.cpp"
        "${RENUT_GPU_DIR}/banjo_renut_checks.cpp"
        "${RENUT_GPU_DIR}/banjo_renut_record.cpp"
        "${RENUT_GPU_DIR}/sa2_renut_pacing.cpp"
        "${RENUT_APP_DIR}/src/renut_engine/display_sync.cpp"
        "${RENUT_APP_DIR}/src/renut_engine/perf/frame_stats.cpp"
        "${RENUT_APP_DIR}/src/renut_engine/sa2_compat/frame_latency.cpp"
        "${RENUT_APP_DIR}/src/renut_engine/sa2_compat/sa2_compat.cpp"
        # Marcadores de GPU por draw (swordman_renut_gpu_markers; patch renut/0014 chama-os).
        "${SM_ROOT}/src/renut_gpu_markers.cpp"
        # Dump de um frame (swordman_renut_frame_dump; patch renut/0015 chama-o).
        "${SM_ROOT}/src/renut_frame_dump.cpp"
        # Sombras e brilho ligados/desligados (swordman_renut_shadows / _bloom; patch renut/0016 chama-o).
        "${SM_ROOT}/src/renut_effects.cpp"
        # Widescreen hor+ do MGR (swordman_aspect; o Renut le a largura em guest/sa2_screen.cpp, patch renut/0022).
        "${SM_ROOT}/src/mgr_widescreen.cpp"
        # O que o jogo pede ao Wwise (bancos, eventos), para o log (audio_trace; SDK patch 0182).
        "${SM_ROOT}/src/mgr_audio_trace.cpp"
        # DLC importados pela launcher (pasta dlc/): instalados com o ContentManager do SDK antes do jogo arrancar.
        "${SM_ROOT}/src/mgr_dlc.cpp"
        # Os shaders do jogo traduzidos no PC (dados do jogo: so builds pessoais).
        "${SM_RENUT_OUT}/shader_cache.cpp")
    set_source_files_properties("${SM_RENUT_OUT}/shader_cache.cpp" PROPERTIES SKIP_PRECOMPILE_HEADERS ON)

    target_include_directories(${NAME} BEFORE PRIVATE
        # O xxhash.h do XenosRecomp, a frente do do SDK (outra versao).
        "${RENUT_XXHASH_DIR}")
    target_include_directories(${NAME} PRIVATE
        "${RENUT_APP_DIR}"
        "${RENUT_APP_DIR}/src"
        "${RENUT_APP_DIR}/src/renut_engine/sa2_compat"
        "${RENUT_GPU_DIR}/shaders"
        "${RENUT_XR_DIR}/XenosRecomp"
        # host_shaders/<nome>.spirv.h
        "${SM_RENUT_OUT}"
        "${REXSDK_ROOT}/src/core"
        # renut_gpu_markers.h (src/), incluido pelo patch renut/0014.
        "${SM_ROOT}/src"
        "${REXSDK_ROOT}/thirdparty/imgui"
        "${CMAKE_BINARY_DIR}/rexglue-sdk/include")
    target_compile_definitions(${NAME} PRIVATE MGR_RENUT_RENDERER=1 SA2_RENUT_RENDERER=1 RENUT_RECOMP SM_HAS_ZEROFG=${SM_HAS_ZEROFG_VAL})
    target_compile_options(${NAME} PRIVATE -march=${MARCH} -ffp-contract=off -fno-strict-aliasing)
    target_link_libraries(${NAME} PRIVATE rex::runtime plume renut_zstd renut_smolv renut_xxhash rex::o1heap android)
    if(SM_HAS_ZEROFG_VAL)
        target_link_libraries(${NAME} PRIVATE zerofg)
    endif()
endfunction()

# Liga o Renut ao libgame.so (<alvo>) e diz ao codigo do app que ele existe (SM_RENUT).
function(sm_renut_setup GAME MARCH)
    set(LIB "mgr_renut_gpu")
    if(NOT GAME STREQUAL "game")
        set(LIB "${GAME}_renut_gpu")
    endif()
    sm_renut_gpu_lib(${LIB} ${MARCH})
    # adrenotools: o driver Vulkan do plume (src/renut_glue.cpp, plume_android_vulkan_library).
    target_link_libraries(${GAME} PRIVATE ${LIB} adrenotools)
    target_compile_definitions(${GAME} PRIVATE SM_RENUT=1 MGR_RENUT_RENDERER=1 SA2_RENUT_RENDERER=1)
    target_include_directories(${GAME} PRIVATE "${RENUT_APP_DIR}" "${RENUT_APP_DIR}/src")
endfunction()
