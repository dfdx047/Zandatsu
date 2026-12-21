# Fase 2 — DLCs Completas (Xbox 360 + Versão PC)

**Versão:** Zandatsu v1.5 (`versionCode = 9`)  
**Data:** 2026-12-21

---

## 1. Diagnóstico Técnico: DLCs no Xbox 360 vs. Versão PC

### 1.1 Versão Xbox 360 (`default.xex` TU0)
- **Trajes / Armaduras DLC (6 pacotes STFS):** na v1.4.1, pacotes STFS modificados ou sem licença ativa no perfil (como os trajes da comunidade **TEAMOZiE Commando Armor** e **TEAMOZiE Ninja Armor**, além dos trajes oficiais Cyborg Ninja, MGS4 Raiden, White Armor, Inferno Armor e Commando Armor) falhavam na verificação de licença `XamContentGetLicenseMask` ou não eram aceitos ao importar arquivos `.zip` diretamente.
  - **Correção `patches/0194` (`license_mask`):** desbloqueio completo das licenças STFS (`license_mask = 4294967295` / `0xFFFFFFFF`), permitindo que todos os pacotes de DLC de trajes sejam montados e reconhecidos pelo jogo sem erro.
  - **Importação direta de `.zip` (`DlcFiles.kt`):** a launcher agora aceita tanto pacotes STFS soltos quanto arquivos `.zip` contendo pacotes de DLC, extraindo e instalando automaticamente em `files/dlc/` com relatório claro de instaladas/ignoradas.
  - **Validação ao vivo no Retroid Pocket 5:** log confirmou **`dlc: 6 instalados agora, 0 com erro`** (incluindo os pacotes TEAMOZiE Commando & Ninja Armor), exibidos na launcher como **`DLC (6)`** e preservados integralmente após `adb install -r` da `v1.4.1` → `v1.5`.
- **Campanhas DLC no Xbox 360 (Jetstream Sam / Blade Wolf) — Nota de Transparência Técnica:**
  - Na versão de **Xbox 360**, as campanhas extras (*DL-Story-01: Jetstream* e *DL-Story-02: Blade Wolf*) exigiam o **Title Update (TU)** do Xbox 360 (`default.xex` atualizado com os ganchos de carregamento das campanhas). Como o binário recompilado de Xbox 360 do Zandatsu é baseado no `default.xex` **TU0** (base sem TU), essas campanhas não podem ser executadas sobre o TU0 sem recompilar outro XEX.
  - **Solução completa entregue na v1.5:** a **Versão PC (Steam)** integrada diretamente no Zandatsu inclui **100% de todas as DLCs nativamente** (`data000.cpk`..`data108.cpk`), sem necessidade de Title Update!

### 1.2 Versão PC (Steam) — TODAS as DLCs Nativas Incluídas
A edição Steam de PC integrada na nova aba **Versão PC** do Zandatsu v1.5 já contém nativamente:
- **DL-Story-01 — Jetstream Sam** (`NEW GAME (JETSTREAM)`)
- **DL-Story-02 — Blade Wolf** (`NEW GAME (BLADE WOLF)`)
- **VR Missions** (todas as missões VR extras)
- **Todos os Trajes / Armaduras** (Cyborg Ninja, MGS4 Raiden, White Armor, Inferno Armor, Commando Armor, Desperado, etc.)

O verificador automático de build em [`PcGame.kt`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/app/src/main/java/com/dfdx047/zandatsu/pc/PcGame.kt) inspeciona a pasta `GameData/` ao lado do `METAL GEAR RISING REVENGEANCE.exe` e exibe em tempo real na aba Versão PC o inventário detectado:
> `DLCs prontas: Jetstream Sam ✓ · Blade Wolf ✓ · VR Missions ✓ · Trajes`

---

## 2. Evidências Reais no Hardware (Retroid Pocket 5)

Screenshots salvos em `/home/dfdx047/AndroidStudioProjects/Zandatsu-v1.5-workdir/screenshots/rp5/`:
- `23-launcher-pc-verified.png` — Aba Versão PC exibindo `Build Steam PC verificada — 100% compatível` e `DLCs prontas: Jetstream Sam ✓ · Blade Wolf ✓ · VR Missions ✓ · Trajes`.
- `35-pc-story-menu.png` — Menu **STORY** dentro da Versão PC exibindo **`NEW GAME (JETSTREAM)`** e **`NEW GAME (BLADE WOLF)`** desbloqueados.
- `37-pc-dlc-jetstream-sam-live.png` — **DLC Jetstream Sam** rodando ao vivo em tempo real no Retroid Pocket 5 a **59.9 FPS (16.7 ms)**!
- `39-release-v15-main.png` — Tela inicial do APK Release `Zandatsu-v1.5.apk` após upgrade `adb install -r` exibindo **`DLC (6)`** preservadas no Xbox 360.

| Conteúdo DLC | Xbox 360 (TU0) | Versão PC (Steam integrada) |
|---|---|---|
| Trajes oficiais + TEAMOZiE (STFS / `.zip`) | **Suportado (6/6 validados, 0 erros)** | **Incluído nativamente** |
| Missões VR | Base + pacotes STFS | **Todas incluídas nativamente** |
| Campanha **Jetstream Sam** (`DL-Story-01`) | Indisponível no TU0 (exige TU) | **Jogável a 60 FPS (validado no RP5)** |
| Campanha **Blade Wolf** (`DL-Story-02`) | Indisponível no TU0 (exige TU) | **Incluída e liberada no menu STORY** |
