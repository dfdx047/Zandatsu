# Fase 4 — Versão de PC Integrada ao Zandatsu (Experimental), Profiling Real e Otimizações (Adreno + Mali)

> ⚠️ **AVISO — VERSÃO DE PC TOTALMENTE EXPERIMENTAL:** a aba **Versão PC** no Zandatsu v1.5 é **100% experimental**. Embora já rode jogável a ~56–60 FPS em Adreno e Mali, ainda está em desenvolvimento ativo e pode apresentar falhas visuais ou de compatibilidade em determinados dispositivos/drivers (por exemplo, céu escuro/preto em GPUs Mali-G615 como o POCO X6 Pro). Para a experiência principal estável, continue usando a versão **Xbox 360**.

**Versão:** Zandatsu v1.5 (`versionCode = 9`)  
**Data:** 2026-12-21  
**Bancada medida:**
- **Retroid Pocket 5** (`192.168.1.89:5555`) — Snapdragon 865 / Adreno 650 / Turnip `v27.0.0-R1`
- **POCO X6 Pro** (`192.168.1.213:5555`) — MediaTek Dimensity 8300-Ultra / Mali-G615 MC6 / Driver Vulkan do sistema

---

## 1. Integração Completa no Launcher Zandatsu

A versão de PC (DFDRecomp x86→ARM64 + DXVK Native) foi integrada diretamente como uma aba nativa **Versão PC** no Zandatsu (`PcScreen.kt`, `PcGame.kt`, `PcGameActivity.kt`), compartilhando overlay, controles touch/gamepad, HUD de desempenho, conquistas e drivers Vulkan:

1. **Verificação automática da build Steam PC suportada:**
   - Valida `METAL GEAR RISING REVENGEANCE.exe` (26.347.008 bytes, SHA-1 `ad6750825e2158a9e5cbaf31f90d23c9e4948746`, chave `.text` SHA-256 `6366556f4caf368a37941cd18ec04640e040c0ec13021b8f05a25b10fec704ce`) e presença da pasta `GameData/`.
   - Detecta automaticamente todas as DLCs incluídas: **Jetstream Sam ✓ · Blade Wolf ✓ · VR Missions ✓ · Trajes**.
   - Se o executável divergir, alerta claramente o usuário (com opção explícita para usuários avançados com mods).
2. **Sincronização bidirecional `GraphicOption` (Launcher ↔ Jogo):**
   - `Documents/MGR/SaveData/GraphicOption` (48 bytes, 12 × `uint32 LE`) sincroniza resolução interna, filtro anisotrópico, motion blur, sombras, brilho, MSAA, Zangeki/Zantime e modo de janela.
   - `syncFromGameIfNewer()` detecta alterações feitas dentro do menu gráfico do próprio jogo (por `mtime`) e importa resolução e modo de janela de volta para a launcher sem sobrescrever nada. **Validado ao vivo no RP5** (`opts[0]=2` → `960x540`, `opts[6]=1` → `window_mode=1` importados em `shared_prefs/pc_game.xml`).
3. **Janela, VSync, Proporção, Resolução Livre e Idioma:**
   - Modos **Tela cheia / Sem bordas / Janela**, toggle **VSync** (`MGR_VSYNC` ligado diretamente ao `hostPresentInterval()` do `d3d9_bridge.cpp`), proporção `16:9` ou `Preencher tela`, resoluções livres (`360p` até `1080p` / Nativa), **FSR 1.0 / CAS**, e idioma nativo via `MGR_LANGUAGE` (`pt` → `0x0416`, `es` → `0x0C0A`, `ja` → `0x0411`, `en` → `0x0409`).
4. **Overlay unificado + Conquistas Steam:**
   - Correção de `ViewTreeLifecycleOwner` / `ViewTreeSavedStateRegistryOwner` em `GameOverlay.kt` para hospedar Compose dentro de `NativeActivity` (`PcGameActivity`) sem crashes.
   - Hook em `ISteamUserStats::SetAchievement` (vtable slot 7, `+0x1C`) ligado via `nativePollAchievements()` ao mesmo banner animado e som de conquista da versão Xbox 360.
   - Controles compactos automáticos nos menus via `nativeUiMode()`.
5. **Empacotamento criptografado e compacto:**
   - `libmgrpc.zdat` empacotado com `--xz` caiu de ~69 MB para **44,8 MB** (chave derivada da `.text` do executável Steam do usuário; auditado com **0 vazamentos** no `check-clean-pc`).

---

## 2. Achado Crítico de Compatibilidade em GPUs Mali (POCO X6 Pro)

Ao testar o APK Release no **POCO X6 Pro (Mali-G615 MC6, driver r44p1 Vulkan 1.3)**, o logcat revelou imediatamente um crash fatal que afetaria **todos os aparelhos Mali**:

```text
W/DXVK: Found device: Mali-G615 MC6 (Mali-G615 MC6 44.1.0)
W/DXVK:   Skipping: Device does not support required feature 'textureCompressionBC'
W/DXVK:   Skipping: Device does not support required feature 'maintenance5' (extension: VK_KHR_maintenance5)
E/libc++abi: terminating due to uncaught exception of type dxvk::DxvkError
```

**Causa raiz:** `libdxvk_android.so` (DXVK 2.7.1) exige `VK_KHR_maintenance5` (`vkCmdBindIndexBuffer2KHR`, `VkPipelineCreateFlags2CreateInfo`), ausente nos drivers Mali r44p1 Vulkan 1.3, e rejeitava GPUs sem `textureCompressionBC` (DXT1/3/5 em hardware).

**Correção aplicada:**
- Substituição de `build/pc/jnilibs/arm64-v8a/libdxvk_android.so` pela build universal **DXVK 1.9.2b Android** (`PC Version/build/pc/android-mt/dxvk/libdxvk_android.so`, 3,1 MB stripped — 1 MB menor!), que:
  - Roda sobre Vulkan 1.1+ sem exigir `VK_KHR_maintenance5` nem `textureCompressionBC` / `shaderClipDistance` / `depthClamp`;
  - Ativa automaticamente o decodificador **`CPU DXT fallback`** já existente no `d3d9_bridge.cpp` em GPUs Mali;
  - Inclui **FSR 1.0 (EASU + RCAS)** e **CAS** em `present_fx.cpp`;
  - Funciona de forma universal em **Adreno (Turnip e Sistema)** e **Mali (Sistema)**.
- **Correção adicional para MSAA em GPUs Mali (`d3d9_bridge.cpp`):** o Mali-G615 MC6 rejeita `MultiSampleType=2` (`Samples: 2`) em `X8R8G8B8` (`D3DERR_NOTAVAILABLE` `0x8876086a`), o que impedia o boot quando o usuário ativava MSAA 2× ou o preset *High (1080p)*. Adicionado fallback automático gracioso para `D3DMULTISAMPLE_NONE` em `CreateDevice`, `Reset`, `CreateRenderTarget` e `CreateDepthStencilSurface` (validado ao vivo no POCO X6 Pro com MSAA 2× ativo: fallback imediato + **59,7 FPS**).
- **Áudio das cutscenes `.usm` via XAudio2 → AAudio + fix de deadlock ao pular cutscenes (`guest_xaudio2.inc` + `audio_mixer.h`):** o XAudio2 2.7 usado pelo CRI Mana nas cutscenes de PC era apenas um relógio silencioso e seu `FlushSourceBuffers()` deixava o primeiro buffer preso na fila quando a voice estava parada (`!v->running`), causando deadlock/tela preta no CRI Mana ao pular `ev0000.usm`. Implementada mixagem real em tempo real (PCM 8/16/32-bit e IEEE Float 32-bit, Mono/Stereo/5.1 downmix) direto no `AAudioStream` e esvaziamento completo da fila no `FlushSourceBuffers()` com voice parada (spec XAudio2 2.7). Validado ao vivo no POCO X6 Pro pulando tutorial + pulando `ev0000.usm` → transição imediata para `R-00` (`phase=0xa10`, `GAMEPLAY`) em ~2 s!
- **Pular cutscenes no touch (`d3d9_bridge.cpp` + `GameOverlay.kt`):** `evtPause` (`0x01DC2D78`) incluído na detecção de pausa de cutscene e botão `START` durante cutscenes agora exibe imediatamente o D-pad + A/B compactos e habilita toque/swipe na tela para navegar até *Pular/Skip*.
- *Resultado imediato no POCO X6 Pro:* de crash imediato no boot para **57,5–59,8 FPS** em 720p (4.201 chamadas D3D9/quadro, `bridge ~2,31–2,93 ms/frame`, temperatura da bateria **32,6 °C**)!

---

## 3. Profiling Real de CPU por Thread e Otimização (Antes × Depois)

### 3.1 Diagnóstico Real no Hardware (Retroid Pocket 5 — `top -H` + Chrome Trace 1s)
Capturamos um Chrome trace de 1 segundo em combate 60 FPS (`/home/dfdx047/AndroidStudioProjects/Zandatsu-v1.5-workdir/pc_trace_before.json`, **49.250 eventos/s**) e `top -H` por thread:
1. **96% de todas as ~13.538 esperas/s** ocorriam nos **semáforos do job dispatcher** da PlatinumGames (`0xf00a0000..0xf00a0007`, workers `MGR-G7..MGR-G10` ↔ `MGR-G23`).
2. Antes da otimização, cada `WaitForSingleObject` / `ReleaseSemaphore` adquiria **dois mutexes globais** (`guestSyncMutex` + `guestSignalMutex`) e varria `activeWaiters[]` → ~40.000 locks globais/s + ~20.000 syscalls futex/s → **`81% sys` CPU** e **`228%` CPU total** em 60 FPS!
3. A thread `MGR-Timer` fazia polling fixo a cada 1 ms (1.000 wakeups/s, consumindo `2,0%` CPU mesmo ociosa).
4. Threads do guest não tinham nomes legíveis no `top -H` (apareciam todas como `Thread-2`).

### 3.2 Otimizações Implementadas em `PC Version/pc/runtime/`
- **Semáforo lock-free por handle (`GuestSemaphore` em `guest_threads.inc` e `guest_mgr.inc`):** `std::atomic<int32_t> count` + `std::atomic<uint32_t> waiters` + `futexWaitInt32Ms` / `futexWakeN` direto no fast-path de `waitThread()` e `releaseSemaphore()`, eliminando `guestSyncMutex` e `guestSignalMutex` no caminho quente (96% das sincronizações).
- **Zero busy-spin desperdiçado (`semSpinUs = 0` e `spinUs = 0` por padrão):** validado em A/B real no RP5 (`semSpinUs=60` elevou CPU para `239%`, enquanto `semSpinUs=0` derrubou para **`182%`**, mantendo 59,8 FPS cravados!).
- **Sleep adaptativo em `runGuestTimers()`:** dorme diretamente até `next->due` (1..50 ms) em vez de acordar a cada 1 ms → `MGR-Timer` caiu de **`2,0%` para `0,0%`**.
- **Nomeação de threads via `pthread_setname_np` (`MGR-G<id>`, `MGR-Timer` e `SetThreadName` `0x406D1388`)** para diagnóstico imediato no `top -H`.

### 3.3 Tabela Comparativa Real — Antes × Depois (Retroid Pocket 5, SD 865 / Adreno 650 / Turnip)

| Cenário & Métrica | Antes (Baseline v1.5 inicial) | Depois (v1.5 final, lock-free + `spin=0`) | Delta |
|---|---|---|---|
| **Gameplay 60 FPS — CPU Total (`top`)** | **228%** (`147% user + 81% sys`) | **182%** (`110% user + 72% sys`) | **-46 p.p. (-20,2% CPU total)** |
| **Gameplay 60 FPS — CPU Idle (800% max)** | 558% idle | **605% idle** | **+47 p.p. de folga** |
| **Gameplay 60 FPS — Workers `MGR-G7..G10`** | 64% (`17+17+16+14%`) | **52%** (`14+13+13+12%`) | **-19% CPU nos workers** |
| **Gameplay 60 FPS — `MGR-Timer`** | 2,0% (1.000 wakeups/s) | **0,0%** | **-100%** |
| **Gameplay 60 FPS — Bridge D3D9** | 2,41–3,15 ms/frame | **2,12–2,64 ms/frame** | **Mais leve e estável** |
| **Gameplay 60 FPS — FPS medido** | 59,7–59,9 FPS | **59,8–60,0 FPS** | **60 FPS cravados** |
| **Menu Principal 30 FPS — CPU Total** | **157%** (`119% user + 38% sys`) | **132–135%** (`101–106% user + 29–31% sys`) | **-25 p.p. (-16% CPU total, -24% sys%)** |
| **Menu Principal 30 FPS — CPU Idle** | 629% idle | **655% idle** | **+26 p.p. de folga** |

### 3.4 Medição Real no POCO X6 Pro (Dimensity 8300-Ultra / Mali-G615 MC6, Driver do Sistema)

#### Correções específicas para GPUs Mali / Dimensity (v1.5)
- **Corrupção gráfica + `VK_ERROR_DEVICE_LOST` eliminados:** `MGR_DXVK_FP16=0` (desativa `RelaxedPrecision` FP16 forçado em fragment shaders do DXVK 1.9.2b que corrompia sombras/HDR/iluminação em Mali Valhall), `MGR_DXVK_FRAG_BARRIER=0` (preserva `VERTEX_SHADER_BIT` nas barreiras de render target exigidas pelo tiler Mali) e `MGR_DXVK_DESC_CACHE=0` (evita reuso inválido de descriptor sets), ativados automaticamente quando `!DriverRepository.isAdreno()`.
- **Perfil `dxvk_mgr.conf` dedicado a Mali (`MGR_GPU_MALI=1`):** `floatEmulation=True`, `strictPow=True`, `invariantPosition=True`, `forceSamplerTypeSpecConstants=True`, `strictConstantCopies=False`, `deferSurfaceCreation=True`, `samplerAnisotropy=0` e `maxFrameLatency=3`, com guarda de filtro `VK_FILTER_NEAREST` em formatos sem `SAMPLED_IMAGE_FILTER_LINEAR_BIT` e proteção de `COLOR_ATTACHMENT_BLEND_BIT` no DXVK 1.9.2b.
- **ADPF multi-thread (`MGR_ADPF_ALL=1` + filtro de TIDs vivas via `tgkill`):** evita rejeição de `APerformanceHint_setThreads` por threads guest encerradas (`ADPF session threads: 18 (ok, r=0)`), sustentando os núcleos BIG no Dimensity 8300-Ultra.
- **Botão "Importar pasta" na aba Versão PC:** seletor nativo do Android (SAF) com busca recursiva por `METAL GEAR RISING REVENGEANCE.exe` para selecionar a pasta do jogo em 1 toque.
- **Gatilhos LT/RT corrigidos (`mgr_android_main.cpp`):** eixo Z corrigido de `leftTrigger - rightTrigger` para `rightTrigger - leftTrigger`, garantindo **LT = Modo Lâmina / Zandatsu** e **RT = Corrida Ninja** tanto no toque quanto no controle físico.
- **Problema conhecido (experimental em Mali-G615):** o shader de céu (`B0BC23AB780EBBFC`) ainda renderiza escuro/preto no driver Mali r44p1 do POCO X6 Pro (demais elementos 3D, Raiden, prédios, carros, sombras, combate e HUD funcionam a 56–59 FPS). Será corrigido em uma atualização futura.

| Métrica (1280×720, Driver Mali do Sistema, Release v1.5) | Antes (Adreno defaults em Mali) | Depois (Perfil Mali + ADPF) |
|---|---|---|
| Qualidade gráfica em R-00 (sombras, reflexos, HDR, combate) | Glitches graves + `VK_ERROR_DEVICE_LOST` | **100% limpo (0 glitches, 0 device lost)** |
| FPS em telas iniciais / logos | 59,5 FPS | **59,7–59,9 FPS** (`bridge 0,66–1,25 ms/f`) |
| FPS em gameplay R-00 rua aberta (~10.000 calls D3D9/frame, 720p) | ~41 FPS (instável) | **55,9–57,1 FPS estáveis** (`present 0,11 ms`) |
| FPS em gameplay 3D VR (4.201 calls D3D9/frame) | 57,4–59,3 FPS | **58–60 FPS** |
| Botões touch `LT` (Zandatsu) e `RT` (Correr) | Trocados | **Corrigidos e validados ao vivo** |
| Temperatura da bateria durante gameplay | 32,6 °C | **32,4–34,7 °C** |

---

## 4. Evidências Visuais

- **RP5 (`screenshots/rp5/`):** `23-launcher-pc-verified.png`, `26-pc-mainmenu.png`, `29-pc-combat60-after-ptbr.png`, `35-pc-story-menu.png`, `37-pc-dlc-jetstream-sam-live.png` (Jetstream Sam a **59,9 FPS**).
- **POCO X6 Pro (`screenshots/poco/`):** `03-poco-pc-tab.png`, `06-poco-pc-mali-boot.png` (59,5 FPS + controles compactos), `08-poco-pc-title.png`, `10-poco-pc-gameplay60.png` (Raiden 720p no Mali-G615 MC6 a **57,4–59,3 FPS**).
