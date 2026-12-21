# Fase 3 — Sistema Completo de Conquistas In-Game (Xbox 360 + Versão PC)

**Versão:** Zandatsu v1.5 (`versionCode = 9`)  
**Data:** 2026-12-21  
**Issue relacionada:** [#160](https://github.com/dfdx047/Zandatsu/issues/160)

---

## 1. Resumo das Entregas

Na v1.4.1, as conquistas existiam apenas como uma tela estática na launcher (sem notificações durante o jogo, sem som e sem consulta dentro do menu in-game). Na v1.5, o sistema foi completado ponta a ponta para **ambas as versões (Xbox 360 e PC)**:

1. **Banner animado in-game (não rouba foco nem bloqueia input):**
   - Implementado em [`AchievementToastView.kt`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/app/src/main/java/com/dfdx047/zandatsu/game/AchievementToastView.kt) e integrado ao [`GameOverlay.kt`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/app/src/main/java/com/dfdx047/zandatsu/game/GameOverlay.kt).
   - Entra suavemente do topo central com animação de expansão/fade, exibe ícone oficial da conquista, título, subtítulo/descrição, valor em Gamerscore (`XXG`) e progresso acumulado (`N/50`), permanecendo ~3,8 s antes de recolher.
   - `isClickable = false`, `isFocusable = false` e fila sequencial caso múltiplas conquistas desbloqueiem juntas.
   - Configurável em **Configurações → Conquistas**: liga/desliga banner visual, liga/desliga som e botão **Testar notificação** (testado ao vivo na launcher e durante o jogo).

2. **Som sintetizado de conquista (estilo console clássico, sem assets proprietários):**
   - Implementado em [`AchievementChime.kt`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/app/src/main/java/com/dfdx047/zandatsu/game/AchievementChime.kt) via `AudioTrack` PCM 16-bit 44,1 kHz com acorde duplo harmônico sintetizado em memória (envelope ADSR suave, zero arquivos de áudio de terceiros).

3. **Ícones oficiais extraídos dinamicamente do `default.xex` do usuário (XDBF):**
   - [`XexIconExtractor.kt`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/app/src/main/java/com/dfdx047/zandatsu/data/XexIconExtractor.kt) extrai os recursos PNG reais (seção XDBF `XSRC` / `IMAG`) diretamente do `default.xex` fornecido pelo usuário e faz cache em `files/achievement_icons/`.
   - **Zero assets proprietários no APK** (verificado pelo `tools/check-clean.py`).
   - Os ícones são exibidos tanto na tela de Conquistas da launcher quanto no banner in-game e na nova aba de Conquistas do menu lateral in-game.

4. **Bridge nativo Xbox 360 (`XamUserWriteProfileSettings` / `AchievementManager`):**
   - [`game_state_jni.cpp`](file:///home/dfdx047/AndroidStudioProjects/ProjectSwordMan/src/game_state_jni.cpp) expõe `pollAchievementsJson()` lendo eventos novos do `ks->achievements()` (ReXGlue SDK) sem travar a thread de renderização, enviando JSON com `id`, `title`, `description`, `gamerscore` e `unlocked_at_filetime` para o `GameOverlay`.

5. **Persistência real entre sessões e updates (`adb install -r`):**
   - As conquistas desbloqueadas persistem em `files/game/achievements/4B4E080A.toml` (mesmo formato TOML do ReXGlue), preservadas integralmente ao atualizar da `v1.4.1` para a `v1.5` via `adb install -r`.

6. **Aba de Conquistas no Menu In-Game (`AndroidMenu.kt`):**
   - Adicionada a aba **Conquistas** diretamente no menu lateral in-game (`InGameMenu` / `AndroidMenu.kt`), com barra de progresso total (`X / 50`, `Y / 1000G`), filtro/destaque visual entre desbloqueadas e bloqueadas, descrição oculta para conquistas secretas até o desbloqueio e ícones XDBF.

7. **Paridade na Versão PC (Hook Steam `ISteamUserStats::SetAchievement`):**
   - No runtime de PC (`PC Version/pc/runtime/guest_mgr.inc` e `mgr_android_main.cpp`), a interface `SteamUserStats` intercepta `SetAchievement` (vtable slot 7, `+0x1C`), `GetAchievement` (slot 6) e `StoreStats` (slot 10), enfileirando conquistas desbloqueadas e expondo `nativePollAchievements()` para o mesmo `GameOverlay` exibir o banner animado e tocar o som de conquista.

---

## 2. Validação no Hardware Real (Retroid Pocket 5)

Evidências capturadas em `/home/dfdx047/AndroidStudioProjects/Zandatsu-v1.5-workdir/screenshots/rp5/`:
- `03-launcher-achievements.png` — Tela de Conquistas da launcher em PT-BR exibindo todas as **50 conquistas** com os ícones PNG reais extraídos do `default.xex` (XDBF).
- `04-achievement-banner-test.png` — Teste ao vivo do banner animado no topo (`CONQUISTA DESBLOQUEADA · Rules of Nature · 25G`) + toque do som sintetizado.
- `09-game360-ingamemenu-achievements.png` — Aba de Conquistas aberta ao vivo dentro do menu lateral durante o jogo no Retroid Pocket 5.

| Critério | Resultado |
|---|---|
| Extração XDBF de ícones do `default.xex` (sem assets no APK) | Aprovado (50 ícones PNG em cache local) |
| Banner animado não bloqueia toque/controle | Aprovado |
| Som sintetizado + toggles independentes + botão de teste | Aprovado |
| Aba Conquistas no menu lateral in-game | Aprovado |
| Persistência após fechar app e após `adb install -r` | Aprovado |
| Hook `SteamUserStats::SetAchievement` na Versão PC | Implementado e ligado ao `GameOverlay` |
