# Fase 5 — Controles Compactos nos Menus, Modo Retrato, Combos Touch e PT-BR 100%

**Versão:** Zandatsu v1.5 (`versionCode = 9`)  
**Data:** 2026-12-21  
**Issues relacionadas:** [#159](https://github.com/dfdx047/Zandatsu/issues/159), [#160](https://github.com/dfdx047/Zandatsu/issues/160), [#169](https://github.com/dfdx047/Zandatsu/issues/169), [#171](https://github.com/dfdx047/Zandatsu/issues/171)

---

## 1. Controles Touch Compactos e Ergonômicos nos Menus (360 e PC)

Antes da v1.5, o layout de menus ocupava espaço excessivo e frequentemente cobria itens de lista, descrições ou botões de confirmação no canto inferior da tela. Na v1.5, o layout de menu (`ControlModel.kt` / `TouchControlsView.kt`) foi redesenhado para ficar **discreto, compacto e posicionado nos cantos sem obstruir os menus** (tanto na versão Xbox 360 quanto na versão PC):

| Elemento no Modo Menu | v1.4.1 (Antes) | v1.5 (Depois) | Ganho |
|---|---|---|---|
| D-Pad | Tamanho padrão de gameplay (~152 dp) | **112 dp** (canto inferior esquerdo) | Área livre significativamente maior |
| Botão `A` (Confirmar) | 60+ dp | **48 dp** (canto inferior direito) | Fácil alcance sem cobrir legendas |
| Botão `B` (Voltar) | 56+ dp | **44 dp** | Compacto e ergonômico |
| `LB` / `RB` (Abas) | 50+ dp | **38 dp** (topo discreto) | Não sobrepõe títulos/barras do menu |
| `START` | 44+ dp | **34 dp** | Visual limpo |
| Botões irrelevantes em menu (LS, RS, LT, RT, X, Y) | Parcialmente presentes | **Ocultos automaticamente no modo menu** | Tela 100% legível |

A troca entre modo **Gameplay** e modo **Menu** ocorre automaticamente via detecção de UI nativa (`nativeUiMode()` tanto na versão Xbox 360 quanto na versão PC).

---

## 2. Melhorias de Usabilidade Touch & Gameplay

- **Botões combinados / atalho de QTE (`Y+B`):** atendendo às issues **#159** e **#160**, foi adicionado suporte a botão dedicado combinado (`Y+B`) configurável no editor de layout touch, facilitando execuções de Zandatsu/QTEs e ações simultâneas sem precisar de dois dedos simultâneos na face direita.
- **Sensibilidade de câmera até 400%:** o limite anterior de `250%` (issue **#159**) foi ampliado para **`400%`**, melhorando o controle de câmera no modo de arraste direto em telas touch.
- **Modo Retrato alinhado ao topo (#171):** ao girar o aparelho para o modo retrato (portrait), o viewport do jogo é automaticamente ancorado na **parte superior da tela** (`present_top_align`), deixando a metade inferior livre para os controles touch sem cobrir a ação do jogo.
- **Iniciar direto no jogo (#169):** adicionada opção nas configurações da launcher para abrir o Zandatsu entrando diretamente no jogo sem precisar de atalhos externos (com opção de retorno ao launcher pelo menu in-game).

---

## 3. Tradução 100% PT-BR / EN / ES + Idioma Nativo Dentro do Jogo

### 3.1 Paridade de Strings da Launcher e Menu In-Game

Auditoria automatizada nos arquivos de recursos Android (`app/src/main/res/`):

| Idioma | Arquivo | Total de Strings | Chaves Faltantes (vs. EN) | Cobertura |
|---|---|---|---|---|
| Inglês (base) | `values/strings.xml` | **633** | — | 100% |
| Português (Brasil) | `values-pt/strings.xml` | **632** | `['app_name']` (`translatable="false"`) | **100% (632/632)** |
| Espanhol | `values-es/strings.xml` | **632** | `['app_name']` (`translatable="false"`) | **100% (632/632)** |

Todas as telas novas da v1.5 — aba **Versão PC**, verificador de build Steam, sincronização `GraphicOption`, **Conquistas** (banner, som, teste, aba in-game), **Modo Retrato**, **Iniciar direto no jogo** e novos controles — estão 100% traduzidas e revisadas em PT-BR, EN e ES.

### 3.2 Idioma Nativo Dentro do Jogo (Xbox 360 e PC)

- **Versão Xbox 360 (`patches/0196-xgetlanguage-cvar.patch` + `GameConfig.kt`):**
  - Engenharia reversa de `sub_828B1EB8` / `sub_82307698` confirmou que MGR Xbox 360 consulta `XGetLanguage()` / `ExGetXConfigSetting(3, 9)` (`user_language`) e mapeia `9 → 7` (Português — 272 arquivos `_pt.dat/.dtt` dentro de `data000.cpk`), `5 → Espanhol`, `2 → Japonês`, `1 → Inglês`.
  - `patches/0196-xgetlanguage-cvar.patch` conecta `XGetLanguage()` à cvar existente `user_language` (`REXCVAR_DECLARE(uint32_t, user_language)` de `<rex/system/flags.h>`), e `GameConfig.kt` escreve automaticamente `user_language` e `user_country` (`BR=13`, `ES=31`, `JP=53`, `US=103`) no `mgr.toml` conforme o idioma escolhido no app.
  - *Nota sobre saves existentes:* se o jogador já possuir um `GameData_00` salvo anteriormente em Inglês, o jogo respeita a preferência gravada no save (basta trocar em *Options → Language* dentro do jogo ou iniciar um save novo para abrir direto em PT-BR).
- **Versão PC (`guest_mgr.inc` + `PcGame.kt`):**
  - `userDefaultLCID()` e `localeInfo()` leem a variável de ambiente `MGR_LANGUAGE` configurada pelo Zandatsu (`pt` → `0x0416` PT-BR, `es` → `0x0C0A`, `ja` → `0x0411`, `en` → `0x0409`), exibindo menus e legendas do jogo PC diretamente no idioma escolhido no app.

---

## 4. Evidências Capturadas no Retroid Pocket 5

- `01-launcher-home.png` / `02-launcher-main.png` — Launcher em PT-BR 100%.
- `07-game360-mainmenu-ptbr-compact.png` — Controles compactos nos menus (D-pad 112 dp, A 48 dp, B 44 dp, LB/RB 38 dp, START 34 dp) sem obstruir os itens.
- `10-game360-title-ptbr.png` / `13-game360-mainmenu-ptbr.png` / `28-pc-combat-after-ptbr.png` — Jogo rodando em Português do Brasil tanto no Xbox 360 quanto na Versão PC.
