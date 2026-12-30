// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

// Zandatsu (12/11): DLC importados pelo jogador.
//
// Os DLC do MGR no 360 (Jetstream, Blade Wolf, VR Missions, trajes) são pacotes STFS ("LIVE") só com dados:
// data101..108 (.cpk/.dat), vídeos .usm, som e SPA.BIN. O código que os usa já está no default.xex: falta o jogo
// encontrá-los onde a XAM os procura. A launcher copia cada pacote escolhido para <pasta do app>/dlc/; aqui, antes do
// jogo arrancar, cada pacote novo é instalado com o ContentManager do SDK (o "Install Content" do Xenia: monta o STFS
// e extrai para <dados>/0000000000000000/<TitleID>/00000002/<nome>/, mais o .header com a licença do pacote). Uma
// marca "<nome>.instalado" (com o nome do DLC) evita repetir e o pacote original é apagado (a cópia extraída chega).
//
// 12/11 (Odin 2 Mini): um pacote danificado (Wolf's Side Story de um RAR com 202 blocos estragados) derrubava o jogo
// em todos os arranques. Agora: "<nome>.a_instalar" antes de instalar; se o jogo cair a meio, no arranque seguinte
// essa marca ainda la esta e o pacote passa a "<nome>.danificado" (a launcher mostra-o) sem nova tentativa. Um erro
// devolvido pelo SDK (patch 0192: cadeia de blocos partida) faz o mesmo logo.

#include <cstdio>
#include <filesystem>
#include <fstream>
#include <string>
#include <system_error>
#include <vector>

#include <rex/logging.h>
#include <rex/system/kernel_state.h>
#include <rex/system/xam/content_manager.h>

#if defined(__ANDROID__)
#include <rex/main_android.h>
#endif

namespace {

bool LooksLikeStfs(const std::filesystem::path& path) {
  std::ifstream f(path, std::ios::binary);
  char magic[4] = {};
  if (!f.read(magic, 4)) return false;
  const std::string m(magic, 4);
  return m == "LIVE" || m == "PIRS" || m == "CON ";
}

// O nome no cabecalho STFS (0x411, UTF-16 big-endian), so ASCII (chega para os nomes dos DLC do MGR).
std::string PackageDisplayName(const std::filesystem::path& path) {
  std::ifstream f(path, std::ios::binary);
  char raw[0x80] = {};
  f.seekg(0x411);
  if (!f.read(raw, sizeof(raw))) return path.filename().string();
  std::string name;
  for (size_t i = 0; i + 1 < sizeof(raw); i += 2) {
    const char16_t c = char16_t((uint8_t(raw[i]) << 8) | uint8_t(raw[i + 1]));
    if (c == 0) break;
    name += c < 0x80 ? char(c) : '?';
  }
  return name.empty() ? path.filename().string() : name;
}

void WriteMarker(const std::filesystem::path& marker, const std::string& text) {
  if (FILE* f = std::fopen(marker.c_str(), "w")) {
    std::fputs(text.c_str(), f);
    std::fclose(f);
  }
}

std::filesystem::path WithSuffix(std::filesystem::path p, const char* suffix) {
  p += suffix;
  return p;
}

}  // namespace

void SwordManInstallImportedDlc() {
#if defined(__ANDROID__)
  const std::filesystem::path dir = rex::GetAndroidAppDirectory() / "dlc";
#else
  const std::filesystem::path dir = std::filesystem::current_path() / "dlc";
#endif
  std::error_code ec;
  if (!std::filesystem::is_directory(dir, ec)) return;
  auto* state = REX_KERNEL_STATE();
  auto* content = state ? state->content_manager() : nullptr;
  if (!content) {
    REXLOG_WARN("dlc: sem ContentManager, pacotes por instalar ficam para a próxima");
    return;
  }
  // Onde o ContentManager extrai: <app>/mgr/0000000000000000/<TitleID>/00000002/<pacote>/.
  const std::filesystem::path extracted_root = dir.parent_path() / "mgr" / "0000000000000000" / "4B4E080A" / "00000002";
  // Pacote que nao instala: marca "danificado" com o nome, sem o pacote nem o que ficou meio extraido.
  auto give_up = [&](const std::filesystem::path& path, const std::string& name) {
    WriteMarker(WithSuffix(path, ".danificado"), name);
    std::filesystem::remove(WithSuffix(path, ".a_instalar"), ec);
    std::filesystem::remove_all(extracted_root / path.filename(), ec);
    std::filesystem::remove(extracted_root.parent_path() / "Headers" / "00000002" / WithSuffix(path.filename(), ".header"), ec);
    std::filesystem::remove(path, ec);
  };
  uint32_t installed = 0, skipped = 0, failed = 0;
  std::vector<std::filesystem::path> packages;
  for (const auto& entry : std::filesystem::directory_iterator(dir, ec)) {
    if (!entry.is_regular_file(ec)) continue;
    const auto& path = entry.path();
    const auto ext = path.extension();
    if (ext == ".instalado") {  // instalado num arranque anterior (o pacote ja saiu)
      ++skipped;
      continue;
    }
    if (ext == ".part" || ext == ".a_instalar" || ext == ".danificado") continue;  // copia em curso / marcas
    packages.push_back(path);
  }
  for (const auto& path : packages) {
    if (std::filesystem::exists(WithSuffix(path, ".instalado"), ec)) continue;
    const std::string name = PackageDisplayName(path);
    if (std::filesystem::exists(WithSuffix(path, ".a_instalar"), ec)) {
      // O arranque anterior caiu a instalar este pacote.
      REXLOG_ERROR("dlc: {} ({}) fez o jogo fechar a instalar: marcado como danificado", path.filename().string(), name);
      give_up(path, name);
      ++failed;
      continue;
    }
    if (!LooksLikeStfs(path)) {
      REXLOG_WARN("dlc: {} não é um pacote do 360 (LIVE/PIRS/CON), ignorado", path.filename().string());
      give_up(path, path.filename().string());
      ++failed;
      continue;
    }
    REXLOG_INFO("dlc: a instalar {} ({}, {:.1f} MB)", path.filename().string(), name,
                double(std::filesystem::file_size(path, ec)) / (1024.0 * 1024.0));
    WriteMarker(WithSuffix(path, ".a_instalar"), name);
    const auto result = content->InstallContent(path);
    if (result != 0) {
      REXLOG_ERROR("dlc: {} ({}) falhou (X_RESULT {:08X}): marcado como danificado", path.filename().string(), name,
                   uint32_t(result));
      give_up(path, name);
      ++failed;
      continue;
    }
    // A marca guarda o nome do DLC (a launcher mostra-o); o pacote sai, o jogo le o que foi extraido.
    WriteMarker(WithSuffix(path, ".instalado"), name);
    std::filesystem::remove(WithSuffix(path, ".a_instalar"), ec);
    std::filesystem::remove(path, ec);
    ++installed;
  }
  REXLOG_INFO("dlc: {} instalados agora, {} já instalados, {} com erro", installed, skipped, failed);
}
