# Fase 7 — Validação Final em Hardware Real e Pacote de Release Zandatsu v1.5

**Versão:** Zandatsu `v1.5` (`versionCode = 9`, base `v1.4.1` `versionCode = 8`)  
**Data:** 2026-12-21  
**Artefato Release Assinado:** [`APK/versao-jogavel/Zandatsu-v1.5.apk`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/APK/versao-jogavel/Zandatsu-v1.5.apk)  
**Tamanho:** `108 MB` (contém Xbox 360 dual-march ARMv8.2 + ARMv8.0 + Versão PC + DXVK universal Mali/Adreno)  
**SHA-256:** `4fbb52042bc705f286ee7fe378a453521c14b050aa2b042f2ce8fac0c7648341`  
**Certificado de Assinatura:** `SHA-256: 1a7325cfc351e27b9edf2882ace9ae2f1891989834de506e545c1f1a3fa9f532` (**idêntico ao `Zandatsu-v1.4.1.apk`**)

---

## 1. Teste Obrigatório de Atualização (`adb install -r` sobre `Zandatsu-v1.4.1.apk`)

Testado ponta a ponta em **ambos** os dispositivos reais da bancada:

| Dispositivo | SoC / GPU / Driver | `v1.4.1` (`vc=8`) → `adb install -r v1.5` (`vc=9`) | Preservação de Arquivos (SHA-256 Antes × Depois) | Resultado |
|---|---|---|---|---|
| **Retroid Pocket 5** (`192.168.1.89:5555`) | Snapdragon 865 / Adreno 650 / Turnip `v27.0.0-R1` | **`Success`** (`versionCode 8 → 9`, `versionName 1.5`) | `default.xex`, `SaveData`, `mgr.toml`, `4B4E080A.toml`, 6 DLCs `.instalado`, driver Turnip — **10/10 idênticos** | **APROVADO** |
| **POCO X6 Pro** (`192.168.1.213:5555`) | Dimensity 8300-Ultra / Mali-G615 MC6 / Sistema | **`Success`** (`versionCode 8 → 9`, `versionName 1.5`) | `default.xex`, `SaveData`, `mgr.toml`, `4B4E080A.toml`, 6 DLCs `.instalado` — **10/10 idênticos** | **APROVADO** |

---

## 2. Auditoria de Limpeza (Zero Código/Assets Protegidos no APK/Git)

| Auditoria | Escopo | Resultado |
|---|---|---|
| `tools/check-clean.py` (Xbox 360) | 462 arquivos do APK + 4.897 arquivos git + 2.532 blobs histórico | **`LIMPO`** (0 arquivos acima do limiar, sem `libgame.so`) |
| `check-clean-pc` (Versão PC) | 462 arquivos do APK vs. `libmgrpc.so` + `METAL GEAR RISING REVENGEANCE.exe` | **`PC LIMPO`** (0 arquivos com código/shaders em claro) |
| Ícones de conquistas XDBF | Extraídos em runtime do `default.xex` do usuário | **Zero ícones/áudios proprietários no APK** |

---

## 3. Tabela Consolidada — Antes (`v1.4.1`) × Depois (`v1.5`)

| Área | `v1.4.1` (Antes) | `v1.5` (Depois) |
|---|---|---|
| **DLCs Xbox 360** | Pacotes sem licença/TEAMOZiE falhavam; sem `.zip` direto | **6/6 DLCs validadas (0 erros)** com `patches/0194` + importação `.zip` |
| **DLCs Completas (Sam / Blade Wolf / VR)** | Indisponíveis no XEX TU0 | **Todas jogáveis na aba Versão PC** (Jetstream Sam validado a **59,9 FPS**!) |
| **Conquistas** | Apenas lista estática na launcher, sem som/banner/aba in-game | **Banner animado in-game + som sintetizado + 50 ícones XDBF + aba in-game + persistência + hook Steam PC** |
| **Versão PC** | Não integrada ao Zandatsu; sem otimização de semáforos; crashava em Mali no DXVK 2.7.1 | **Integrada na aba Versão PC**, verificador Steam, sync bidirecional `GraphicOption`, **-20,2% CPU total (228% → 182%)** no RP5 e **57,4–59,8 FPS no POCO X6 Pro (Mali-G615 MC6)** |
| **Cutscenes `.usm` / Áudio (360)** | Engasgos em SoCs potentes (`#159/#162/#165/#170`) e estalos Wwise (`#157`) | **Micro-spin automático em FMV + unpin de Wwise** (`0 underruns` no RP5) |
| **Crashes pós-cutscene (`#166/#172`)** | Dereferência de `XEvent` obsoleto / race pós-cutscene | **Guarda de kernel `patches/0195`** para handles `XEvent`/`XObject` obsoletos |
| **Controles Touch & Menus** | Botões grandes cobrindo menus; câmera máx. 250%; sem combo QTE; retrato sem alinhamento | **Controles compactos nos menus (D-pad 112 dp, A 48 dp, B 44 dp, LB/RB 38 dp, START 34 dp)**, botão **`Y+B`**, câmera até **400%**, **modo retrato no topo (`#171`)**, **iniciar direto no jogo (`#169`)** |
| **Idiomas** | Strings faltantes + 360 não aplicava PT-BR automaticamente | **100% PT-BR/EN/ES (629/629 strings)** + idioma nativo in-game 360 (`patches/0196`) e PC (`MGR_LANGUAGE`) |
| **Issues Abertas (`#157..#175`)** | 17 issues sem triagem consolidada | **17/17 triadas**, correções aplicadas para todos os bugs reproduzíveis e respostas prontas em [`RESPOSTAS_ISSUES.md`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/reports/v1.5/RESPOSTAS_ISSUES.md) |

---

## 4. Checklist Final de Release

- [x] `versionCode = 9`, `versionName = "1.5"`
- [x] Assinatura idêntica à `v1.4.1` (`1a7325cf...`)
- [x] `adb install -r` por cima da `v1.4.1` validado no **Retroid Pocket 5** (100% preservação)
- [x] `adb install -r` por cima da `v1.4.1` validado no **POCO X6 Pro** (100% preservação)
- [x] `tools/check-clean.py` (**`LIMPO`**) e `check-clean-pc` (**`PC LIMPO`**)
- [x] Versão PC validada em **Adreno 650 / Turnip** (59,8–60,0 FPS) e **Mali-G615 MC6 / Sistema** (57,4–59,8 FPS)
- [x] Arquivos temporários (`cvars.txt`, `mgr_env.txt`, `ui.xml`, `/sdcard/MGRPC` no RP5) limpos dos dispositivos
- [x] `.recomp.json` adicionado na raiz (`#158`)
- [x] `git push origin main` e publicação da GitHub Release `v1.5` com changelog trilíngue (PT-BR / EN / ES) e aviso explícito de que a Versão PC ainda é totalmente experimental (nenhum comentário postado automaticamente nas issues)

---

## 5. Changelog Publicado na GitHub Release (PT-BR · EN · ES)

### 🇧🇷 Português (Brasil)

```markdown
# Zandatsu v1.5

> **Atualização segura:** instale diretamente por cima da v1.4.1 sem desinstalar — seus saves, configurações, DLCs, conquistas e drivers são preservados automaticamente.
>
> ⚠️ **AVISO IMPORTANTE — VERSÃO DE PC TOTALMENTE EXPERIMENTAL:** a nova aba **Versão PC** ainda está em estágio **totalmente experimental**. Embora já seja jogável em diversos aparelhos, pode apresentar bugs gráficos (como o céu escuro/preto em GPUs Mali-G615, ex.: POCO X6 Pro), travamentos ou incompatibilidades dependendo do driver/GPU. Para a experiência principal e mais estável, utilize a versão **Xbox 360**.

### Novidades Principais
- **Versão de PC (Steam) integrada ao Zandatsu *(TOTALMENTE EXPERIMENTAL)*:** nova aba **Versão PC** com botão **Importar pasta** (seletor nativo com busca recursiva do executável), verificação automática da build Steam compatível (`METAL GEAR RISING REVENGEANCE.exe`), suporte às DLCs da versão PC (**Jetstream Sam**, **Blade Wolf**, **Missões VR** e **Trajes**), sincronização bidirecional de `GraphicOption`, modo de janela (Tela cheia / Sem bordas / Janela), VSync, resoluções livres, FSR/CAS e suporte a **Adreno (Turnip/Sistema)** e **Mali (Sistema com decodificação DXT na CPU e fallback automático de MSAA)**.
- **Otimizações e correções na Versão PC *(Experimental)*:**
  - **-20% de uso de CPU:** semáforos lock-free no job dispatcher e timer adaptativo reduziram o uso de CPU em combate 60 FPS de 228% para 182% no Snapdragon 865.
  - **Perfil Mali dedicado + ADPF:** elimina corrupção pesada de iluminação/sombras e `VK_ERROR_DEVICE_LOST` no POCO X6 Pro (Dimensity 8300-Ultra / Mali-G615 MC6), alcançando ~56–59 FPS em 720p. *(Limitação conhecida: o céu ainda aparece escuro/preto em Mali-G615.)*
  - **Áudio nas cutscenes `.usm` (XAudio2 → AAudio) + pular cutscenes sem tela preta:** mixagem real de áudio nas cutscenes de PC, correção de deadlock no `FlushSourceBuffers()` ao pular vídeos e controles touch (D-pad + A/B + toque/swipe) liberados ao pausar cutscenes.
  - **Gatilhos `LT`/`RT` corrigidos no touchscreen e gamepad:** `LT` ativa o Modo Lâmina / Zandatsu e `RT` ativa a Corrida Ninja.
- **Sistema completo de Conquistas in-game (360 + PC):** banner animado no topo (não rouba foco nem bloqueia controles), som sintetizado com toggles independentes e botão de teste, ícones oficiais extraídos do seu `default.xex` (XDBF), nova aba **Conquistas** no menu lateral in-game e hook `ISteamUserStats` na versão PC.
- **DLCs aprimoradas no Xbox 360:** desbloqueio completo de licenças STFS (`license_mask`) e importação direta de arquivos `.zip` de DLC.
- **Controles touch compactos e usabilidade:** controles discretos e compactos automaticamente nos menus (360 e PC), botão combinado **`Y+B`** para QTEs, sensibilidade de câmera até **400%**, tela alinhada ao topo no **modo retrato** (#171) e opção **Iniciar direto no jogo** (#169).
- **Tradução 100% PT-BR / EN / ES + Idioma nativo no jogo:** 100% da interface traduzida e idioma aplicado automaticamente dentro do jogo tanto no Xbox 360 quanto no PC.

### Correções de Bugs & Estabilidade (Xbox 360)
- **Cutscenes `.usm` fluidas (#159, #162, #165, #170):** micro-spin automático durante decodificação CRI Mana elimina engasgos de FMV em Snapdragon 8 Gen 3 / 8 Elite e Dimensity.
- **Áudio sem estalos (#157, #165):** removida a fixação rígida de threads Wwise em núcleos LITTLE subdimensionados.
- **Crashes pós-cutscene (#166, #172):** guarda de kernel contra handles `XEvent`/`XObject` obsoletos nas transições de vídeo (R-03 Monsoon, `ev6050.usm`).
- Adicionado `.recomp.json` na raiz do repositório (#158).

**SHA-256 (`Zandatsu-v1.5.apk`):** `4fbb52042bc705f286ee7fe378a453521c14b050aa2b042f2ce8fac0c7648341`
```

---

### 🇺🇸 English

```markdown
# Zandatsu v1.5

> **In-place upgrade:** install directly over v1.4.1 without uninstalling — your saves, settings, DLCs, achievements, and drivers are preserved automatically.
>
> ⚠️ **IMPORTANT NOTICE — PC VERSION IS COMPLETELY EXPERIMENTAL:** the new **PC Version** tab is still **100% experimental**. While already playable on several devices, expect visual glitches (such as a dark/black sky on Mali-G615 GPUs like POCO X6 Pro), instability, or driver-specific quirks while development continues. For the main stable experience, keep using the **Xbox 360** version.

### Highlights
- **Integrated Steam PC Version *(COMPLETELY EXPERIMENTAL)*:** new **PC Version** tab with one-tap **Import folder** picker (recursive `.exe` detection), automatic Steam build verification (`METAL GEAR RISING REVENGEANCE.exe`), PC DLCs included (**Jetstream Sam**, **Blade Wolf**, **VR Missions**, **Costumes**), bidirectional `GraphicOption` sync, window modes (Fullscreen / Borderless / Windowed), VSync, custom render resolutions, FSR/CAS, and support for **Adreno (Turnip/System)** and **Mali (System driver with CPU DXT fallback and automatic MSAA fallback)**.
- **PC Version Optimizations & Fixes *(Experimental)*:**
  - **-20% total CPU usage:** lock-free job-dispatcher semaphores and adaptive timer sleeping cut 60 FPS gameplay CPU load from 228% to 182% on Snapdragon 865.
  - **Dedicated Mali profile + ADPF:** eliminates severe lighting/shadow corruption and `VK_ERROR_DEVICE_LOST` on POCO X6 Pro (Dimensity 8300-Ultra / Mali-G615 MC6), reaching ~56–59 FPS at 720p. *(Known issue: the sky currently renders dark/black on Mali-G615.)*
  - **`.usm` cutscene audio (XAudio2 → AAudio) + black-screen skip fix:** real-time cutscene audio mixing, fixed CRI Mana `FlushSourceBuffers()` deadlock when skipping cutscenes, and compact touch menu controls + touch/swipe navigation when pausing cutscenes.
  - **Fixed `LT`/`RT` trigger mapping:** `LT` enters Blade Mode / Zandatsu and `RT` activates Ninja Run on both touch and gamepad.
- **Full In-Game Achievements System (360 + PC):** non-intrusive animated top banner, synthesized console-style chime with toggles & test button, official icons extracted from your own `default.xex` (XDBF), new in-game **Achievements** tab in the side menu, and `ISteamUserStats` hook for PC.
- **Xbox 360 DLC Improvements:** full STFS license unlock (`license_mask`) and direct `.zip` DLC import.
- **Compact Menu Controls & Touch QoL:** compact unobtrusive touch layout in menus (360 & PC), optional **`Y+B`** combo button for QTEs, touch camera sensitivity up to **400%**, top-aligned viewport in **portrait mode** (#171), and **Launch directly into game** option (#169).
- **100% PT-BR / EN / ES Localization + Native In-Game Language:** complete UI parity and automatic in-game language selection on both 360 and PC.

### Bug Fixes & Stability (Xbox 360)
- **Smooth `.usm` FMV cutscenes (#159, #162, #165, #170):** automatic wait-spin during CRI Mana decoding fixes cutscene stuttering on Snapdragon 8 Gen 3 / 8 Elite and Dimensity SoCs.
- **Cleaner audio (#157, #165):** stopped hard-pinning Wwise audio threads to weak LITTLE clusters.
- **Post-cutscene crash fixes (#166, #172):** kernel guard for stale `XEvent`/`XObject` handles during FMV transitions (R-03 Monsoon, `ev6050.usm`).
- Added `.recomp.json` manifest for recomp.board (#158).

**SHA-256 (`Zandatsu-v1.5.apk`):** `4fbb52042bc705f286ee7fe378a453521c14b050aa2b042f2ce8fac0c7648341`
```

---

### 🇪🇸 Español

```markdown
# Zandatsu v1.5

> **Actualización segura:** instala directamente encima de la v1.4.1 sin desinstalar — tus partidas guardadas, ajustes, DLCs, logros y drivers se conservan automáticamente.
>
> ⚠️ **AVISO IMPORTANTE — VERSIÓN DE PC TOTALMENTE EXPERIMENTAL:** la nueva pestaña **Versión PC** sigue siendo **100% experimental**. Aunque ya es jugable en varios dispositivos, puede presentar fallos gráficos (como el cielo oscuro/negro en GPUs Mali-G615 como POCO X6 Pro), cierres o incompatibilidades según el driver/GPU. Para la experiencia principal y estable, utiliza la versión de **Xbox 360**.

### Novedades Principales
- **Versión de PC (Steam) integrada *(TOTALMENTE EXPERIMENTAL)*:** nueva pestaña **Versión PC** con botón **Importar carpeta** (búsqueda recursiva del ejecutable), verificación automática de la build de Steam (`METAL GEAR RISING REVENGEANCE.exe`), DLCs de PC incluidos (**Jetstream Sam**, **Blade Wolf**, **Misiones VR** y **Trajes**), sincronización bidireccional de `GraphicOption`, modo de ventana, VSync, resoluciones personalizadas, FSR/CAS y compatibilidad en **Adreno (Turnip/Sistema)** y **Mali (driver del sistema con decodificación DXT en CPU y fallback automático de MSAA)**.
- **Optimizaciones y correcciones en la Versión PC *(Experimental)*:**
  - **-20% de uso de CPU:** semáforos lock-free y temporizador adaptativo reducen el consumo de CPU en combate a 60 FPS de 228% a 182% en Snapdragon 865.
  - **Perfil dedicado para Mali + ADPF:** elimina la corrupción grave de sombras/iluminación y `VK_ERROR_DEVICE_LOST` en POCO X6 Pro (Dimensity 8300-Ultra / Mali-G615 MC6), logrando ~56–59 FPS en 720p. *(Error conocido: el cielo aún se ve oscuro/negro en Mali-G615.)*
  - **Audio en cinemáticas `.usm` (XAudio2 → AAudio) + corrección al saltar cinemáticas:** mezcla de audio real en cinemáticas de PC, corrección del bloqueo en `FlushSourceBuffers()` (pantalla negra al saltar) y controles táctiles activos al pausar cinemáticas.
  - **Gatillos `LT`/`RT` corregidos:** `LT` activa el Modo Espada / Zandatsu y `RT` activa Carrera Ninja tanto en pantalla táctil como en mando.
- **Sistema completo de Logros in-game (360 + PC):** banner animado superior sin robar foco, sonido sintetizado con ajustes y botón de prueba, iconos oficiales extraídos de tu `default.xex` (XDBF), nueva pestaña **Logros** en el menú lateral y hook `ISteamUserStats` en PC.
- **Mejoras de DLC en Xbox 360:** desbloqueo completo de licencias STFS e importación directa de archivos `.zip`.
- **Controles táctiles compactos y mejoras QoL:** controles compactos en menús (360 y PC), botón combinado **`Y+B`** para QTEs, sensibilidad de cámara hasta **400%**, pantalla alineada arriba en **modo vertical** (#171) y opción **Iniciar directo en el juego** (#169).
- **Traducción 100% PT-BR / EN / ES + Idioma nativo dentro del juego** en 360 y PC.

### Correcciones y Estabilidad (Xbox 360)
- **Cinemáticas `.usm` fluidas (#159, #162, #165, #170)** en Snapdragon 8 Gen 3 / 8 Elite y Dimensity.
- **Audio sin chasquidos (#157, #165)** al eliminar la fijación estricta de Wwise en núcleos LITTLE.
- **Cierres tras cinemáticas corregidos (#166, #172)** (R-03 Monsoon, `ev6050.usm`).
- Añadido `.recomp.json` en la raíz del repositorio (#158).

**SHA-256 (`Zandatsu-v1.5.apk`):** `4fbb52042bc705f286ee7fe378a453521c14b050aa2b042f2ce8fac0c7648341`
```

---

## 6. Resumo Enxuto para Vídeo Curto de Divulgação (30–45s)

1. **Abertura (0–5s):** *"Zandatsu v1.5 chegou — a maior atualização até hoje, e você instala direto por cima da v1.4.1 sem perder nenhum save!"*
2. **Versão de PC integrada + Todas as DLCs (5–15s):** Mostra a nova aba **Versão PC** verificando o `.exe` Steam, abrindo **Jetstream Sam** a **60 FPS no Retroid Pocket 5** e gameplay a **~60 FPS no POCO X6 Pro (Mali-G615)** sem precisar de driver custom!
3. **Conquistas In-Game (15–23s):** Banner animado descendo no topo com som clássico, ícones oficiais extraídos do `default.xex` e a nova aba de **Conquistas** dentro do menu lateral durante o jogo.
4. **Cutscenes lisas, Controles Compactos e PT-BR 100% (23–35s):** Mostra os novos controles compactos sem cobrir menus, botão **`Y+B`**, câmera até 400%, modo retrato no topo e cutscenes `.usm` lisas sem engasgos + 100% em Português.
5. **Fechamento (35–40s):** *"Zandatsu v1.5 — Xbox 360 e PC no mesmo app, mais leve (-20% CPU) e pronto para jogar!"*
