# Fase 1 — Auditoria do Repositório e Triagem das 17 Issues Abertas

**Base analisada:** `v1.4.1` (`versionCode = 8`, commit `0d98d11`)  
**Data da auditoria:** 2026-12-21  
**Bancada de testes:**
- **Retroid Pocket 5** (`192.168.1.89:5555`, Snapdragon 865 / Adreno 650 — Turnip)
- **POCO X6 Pro** (`192.168.1.213:5555`, Dimensity 8300-Ultra / Mali-G615 MC6 — driver do sistema)

---

## 1. Mapeamento do Repositório e Branches

- **`main` (Xbox 360 / Zandatsu):** Launcher Kotlin/Jetpack Compose em `app/`, runtime/hooks em `src/` e `app/src/main/cpp/`, patches ReXGlue em `patches/0001..0193`, patches Renut em `patches/renut/0001..0069`.
  - DLCs: `src/mgr_dlc.cpp`, `app/src/main/java/com/dfdx047/zandatsu/data/DlcFiles.kt`.
  - Conquistas: `app/src/main/java/com/dfdx047/zandatsu/data/Achievements.kt` e `AchievementsScreen.kt` (atualmente apenas leitura XDBF na launcher, sem toast/banner/som in-game).
  - Controles: `controls/ControlModel.kt`, `game/TouchControlsView.kt`, `game/GameOverlay.kt`, `game/InGameMenu.kt`.
- **Versão de PC:** pasta isolada `PC Version/` (no `.gitignore` da `main`) e branches `pc/main` e `pc/perf-665` (`d5bcca7` — DFDRecomp x86→ARM64, D3D9→DXVK Native, `app-pc/` com `PcGame.kt`, `PcGameActivity.kt`, `PcScreen.kt`).
- **Assinatura do APK Release (`v1.4.1`):** verificada via `apksigner verify --print-certs` em `Zandatsu-v1.4.1.apk` (SHA-256 `1a7325cfc351e27b9edf2882ace9ae2f1891989834de506e545c1f1a3fa9f532`, corresponde à keystore usada por `app/build.gradle.kts`, garantindo `adb install -r` por cima da `v1.4.1`).

---

## 2. Classificação Completa das 17 Issues Abertas

### A. Bugs Reais de Performance, FMV/Cutscenes, Áudio e Crashes (Prioridade Crítica)

| # | Título | Dispositivo / SoC | Causa Raiz Identificada (Logs / Análise) | Ação na v1.5 |
|---|---|---|---|---|
| **#159** | Cutscenes are very laggy (+ sensibilidade câmera + combos de botões) | OnePlus Pad 2 (SD 8 Gen 3), POCO F6 (SD 8s Gen 3), POCO X8 Pro | **Gargalo CRI Mana:** o decodificador USM divide cada frame em 3 threads (`CriManaDecodeTh` + 2 `XThread`) com ~6.400 handoffs/s via semáforos/eventos. Com `swordman_wait_spin_us = 0`, cada handoff vai a futex/sleep (~17 µs) e o DVFS derruba o clock da CPU, estourando o orçamento de 33 ms e causando engasgos de vídeo + underruns de áudio. Além disso, usuários touch pedem sensibilidade acima de 250% e botões combinados (`Y+B`, `X+A`). | Ativar spin inteligente automático durante decodificação FMV / CRI Mana (e cvar ajustável) + aumentar teto de sensibilidade da câmera touch e suporte a botões combinados/atalho. |
| **#162** | Cpu core usage on decoding fmv movies | Geral | Mesma causa raiz da #159: threads CRI Mana dormindo/acordando via futex e rodando em baixa frequência de CPU ao decodificar `.usm`. | Corrigido pela otimização automática de wait-spin e escalonamento no decodificador FMV. |
| **#165** | [Performance] 1.4.1 — Audio stuttering and frame drops / slowdowns on SD 8 Elite | Redmagic 10 Pro, Odin 3 Max (SD 8 Elite / Adreno 830) | Mesma causa raiz de FMV/CRI Mana (#159) somada a `swordman_audio_little_cores = true` e handoffs de áudio/vídeo no SoC moderno (Oryon sem cores LITTLE clássicos / big.LITTLE heterogêneo). | Corrigir spin de cutscenes + revisar afinidade de cores de áudio (`audio_little_cores`) para evitar pinning prejudicial em SoCs sem cluster LITTLE ou subdimensionado + ajustar buffer/resiliência AAudio. |
| **#170** | Cutscenes lag on Dimensity 7300 / Mali-G615 even at 360p | Tecno Pova Curve 5G (Dimensity 7300 / Mali-G615 MC2) + SD 8 Elite | Mesma causa raiz da #159/#162: gameplay a 60 FPS, mas cutscenes `.usm` engasgam independentemente de resolução (360p) porque o gargalo é CPU/futex no CRI Mana, não GPU. | Corrigido pela otimização automática do CRI Mana / wait-spin. |
| **#157** | Mgr port android audio crackling | Xiaomi Redmi Note 10 Pro `sweet` (SD 732G / Adreno 618 / Turnip v26.0.0-R6) | Logs mostram `Audio Worker` fixado nos 6 núcleos LITTLE (`0..5`), `AK::EventManage` consumindo 55-61% de CPU e picos de 71–188 underruns durante transições/combate. Em SoCs intermediários, prender áudio nos núcleos LITTLE com baixa capacidade agrava estalos. | Revisar `audio_little_cores` (não forçar em clusters fracos / permitir migração quando carga sobe), melhorar margem de fila de áudio / AAudio e evitar starvation de `AK::EventManage`. |
| **#166** | [Bug] Native crash & Black screen (0 FPS) after R-03 Monsoon boss fight cutscene | iQOO Z5 (SD 778G / Adreno 642L / Turnip v26.3.0-R8 gmem) | Logcat mostra: `Unhandled signal 11 at address 0x70` dentro da thread `CriManaDecodeTh` (`tid 24501`, `SIGABRT` via `SIG_DFL` para SIGSEGV) no fim/transição da cutscene pós-Monsoon. | Auditar e corrigir race/null-deref em `CriManaDecodeTh` e teardown de threads/memória na transição de vídeo USM. |
| **#172** | [Crash] Unhandled signal 11 at address 0x38 after ev6050.usm cutscene | OPPO Find X8 (Dimensity 9400 / Mali-G925 / Android 17) | Log mostra `Unhandled guest access violation: read of guest 0x0000000C` na thread `XThreadD4793E00` logo após `ev6050.usm` com `swordman_job_serial = true` (o `JobSerialGuard` detectou e desativou `job_serial` no reinício). | Auditar e corrigir condição de corrida no `swordman_job_serial` / transição de cutscene (`ev6050.usm`), além de garantir fallback seguro automático. |

### B. Limitações de Hardware / Driver ou Má Configuração Recorrente

| # | Título | Dispositivo / SoC | Diagnóstico | Ação na v1.5 |
|---|---|---|---|---|
| **#164** | helio g90t (Mali-G76 MC4, Android 11) | Redmi Note 8 Pro (`begonia`, Helio G90T / Mali-G76 MC4, Android 11 API 30) | Driver de sistema só expõe **Vulkan 1.1.131** (sem `shaderInt64`, sem `descriptorIndexing` suficiente) — Renut indisponível, Xenia sofre `VK_ERROR_DEVICE_LOST` e OOM em ~45-60s. PanVK r8 exige API 31 (usuário forçou API 30 → tela preta por incompatibilidade de swapchain/present em Android 11). | Adicionar aviso claro na launcher quando driver Vulkan < 1.3 (explicando limitação de hardware/driver) e responder com transparência técnica. |
| **#167** | Prueba de GPU: Mali-G57 MC2 (INFINIX X6850) | Infinix X6850 (MT6789 / Helio G99, Mali-G57 MC2, r54p1, Vulkan 1.3.303) | Relatório do antigo "Teste de GPU" da v1.4 (removido na v1.4.1). Todos os testes de GPU passaram (`bc_decode`, `viewport_scissor`, `clear_loadop`, `pipelines`). | Agradecer coleta de telemetria e orientar uso da v1.5 (com modo Automático/Renut calibrado para Mali-G57). |
| **#173** | Prueba de GPU: Mali-G615 MC2 (OPPO CPH2625) | OPPO CPH2625 (MT6878 / Dimensity 7300, Mali-G615 MC2, r44p1, Vulkan 1.3.247) | Relatório do antigo "Teste de GPU" da v1.4. Todos os testes de GPU passaram. | Agradecer coleta e orientar atualização para v1.5 (que também resolve lag de cutscenes no Dimensity 7300). |

### C. Sugestões / Pedidos de Recursos

| # | Título | Pedido | Avaliação & Ação na v1.5 |
|---|---|---|---|
| **#158** | Proposal: a `.recomp.json` for recomp.board | Adicionar `.recomp.json` na raiz do repositório seguindo `https://recomp.fyi/schema/v1.json`. | **Incluir na v1.5** — zero risco, ajuda visibilidade do projeto no recomp.board. |
| **#160** | Suggestions (conquistas, som 360, ícones, menu in-game, botão parry, cheats) | (1) Som + ícones de conquista + visualizar conquistas no menu in-game; (2) Botão opcional de Block/Parry; (3) Cheats (HP infinito, etc.). | **(1) Incluído 100% na v1.5** (Fase 3: notificações in-game, som de conquista, ícones, visualizador no menu in-game). **(2)** Avaliar botão macro/atalho de bloqueio/combos na Fase 5. **(3)** Cheats documentados para versão futura. |
| **#168** | cheats cod e | Pedido de códigos de cheat. | Responder com transparência (fora do escopo de estabilidade da v1.5, considerado para roadmap futuro). |
| **#169** | Launch the app directly into the game? | Opção para abrir o Zandatsu entrando direto no jogo sem precisar de atalho externo. | **Incluir na v1.5** — simples, seguro e muito útil para consoles portáteis (RP5/Odin). |
| **#171** | portrait issue | Ajustar a tela do jogo para a parte superior da tela (alinhamento vertical / modo retrato). | Avaliar opção limpa de alinhamento/topo ou documentar suporte atual (landscape padrão) e responder claramente. |

### D. Issues Vazias / Sem Informações

| # | Título | Conteúdo | Ação |
|---|---|---|---|
| **#163** | `zandatsu` | Corpo vazio. | Resposta educada solicitando detalhes (aparelho, versão e logs via *Exportar logs*). |
| **#175** | `13` | Corpo vazio. | Resposta educada solicitando detalhes (aparelho, versão e logs via *Exportar logs*). |

---

## 3. Padrões Recorrentes de Configuração Identificados

1. **Cutscenes laggy em SoCs potentes (#159, #162, #165, #170):** usuários estavam reduzindo resolução até 360p e desligando sombras/bloom achando que era gargalo de GPU, quando na verdade era o scheduler/futex do CRI Mana. A correção automática no runtime elimina esse problema sem exigir `cvars.txt` manual.
2. **Vulkan < 1.3 em GPUs antigas (#164):** usuários tentam forçar drivers PanVK ou Renut em Android 11 / Vulkan 1.1; um aviso mais claro na aba de Drivers/Gráficos evita frustração.
3. **Controles touch em lutas de chefes (#159, #160):** sensibilidade máxima de 250% era insuficiente no modo direct drag, e QTEs de 2 botões (`Y+B`, `X+A`) são difíceis no touch.
