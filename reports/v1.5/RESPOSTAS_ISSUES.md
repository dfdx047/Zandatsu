# Respostas Prontas para as 17 Issues Abertas do Repositório

> **ATENÇÃO:** Este arquivo contém apenas os rascunhos prontos para revisão do mantenedor. **Nenhum comentário foi postado automaticamente no GitHub.**

---

## #157 — `Mgr port android audio crackling` (EN)
**Autor:** `@Apislahboy7771` · **Dispositivo:** Redmi Note 10 Pro (Snapdragon 732G / Adreno 618 / Turnip)

```markdown
Hi @Apislahboy7771! Thank you for sharing the full log archive — it was very helpful.

Looking at your logs (`AK::EventManage` at 55–61% CPU and 71–188 underruns during transitions), the crackling was caused by the Wwise audio worker being pinned exclusively to the LITTLE cores (`swordman_audio_little_cores = true`), which starved audio mixing on mid-range SoCs during heavy scenes and transitions.

In **Zandatsu v1.5**, we fixed this by:
- Stopping Wwise audio threads from being strictly pinned to weak LITTLE cores so the scheduler can move them when load spikes;
- Adding automatic wait-spin optimization during CRI Mana video/audio transitions to prevent audio buffer underruns.

Please update to **v1.5** (you can install it directly over v1.4.1 without losing your saves) and let us know if the crackling is gone on your Redmi Note 10 Pro!
```

---

## #158 — `Proposal: a .recomp.json so recomp.board shows your projects as you describe them` (EN)
**Autor:** `@neurocontrarian`

```markdown
Hi @neurocontrarian! Great initiative with **recomp.board**.

We added a `.recomp.json` manifest at the root of the repository in **v1.5** following `https://recomp.fyi/schema/v1.json`, describing Zandatsu (Xbox 360 + Steam PC recompilation targets for Android). Feel free to let us know if any extra field would help indexing!
```

---

## #159 — `Cutscenes are very laggy` (+ camera sensitivity & combo buttons) (EN)
**Autor:** `@An-Explorer24x7` · **Dispositivos:** OnePlus Pad 2 (SD 8 Gen 3), POCO F6, POCO X8 Pro

```markdown
Hi @An-Explorer24x7! Thank you for the detailed feedback and logs.

All three points you raised have been addressed in **Zandatsu v1.5**:

1. **Laggy FMV cutscenes (fixed):** Your logs helped pinpoint the exact bottleneck — CRI Mana (`.usm`) decoding uses ~6,400 semaphore/event handoffs per second across 3 worker threads. With `wait_spin_us = 0`, every handoff slept on futex and caused CPU frequency scaling to drop, making cutscenes stutter even on Snapdragon 8 Gen 3. v1.5 enables an automatic micro-spin while CRI Mana FMVs are actively decoding, making cutscenes smooth without needing manual `cvars.txt` tweaks.
2. **Higher touch camera sensitivity:** The maximum touch camera sensitivity has been raised from 250% to **400%**.
3. **Combined QTE button:** We added an optional combined **`Y+B`** touch button (configurable in the Touch Controls Editor) to make QTEs and simultaneous inputs much easier on touchscreens.

In addition, menu touch controls are now more compact and unobtrusive. Please test **v1.5** and let us know how it feels!
```

---

## #160 — `Suggestions` (Achievements sound/icons/in-game tab, parry/QTE button, cheats) (EN)
**Autor:** `@ShinyKick11`

```markdown
Hi @ShinyKick11! Thanks for the great suggestions.

In **Zandatsu v1.5**, we implemented the full **Achievements system** you requested:
- **Animated in-game achievement banner** (non-intrusive, does not steal focus or block touch/gamepad input);
- **Synthesized console-style achievement chime** (with independent sound/banner toggles and a *Test notification* button in Settings);
- **Official achievement icons** extracted directly from your own `default.xex` (XDBF) and shown in the launcher, in-game banner, and side menu;
- **In-game Achievements tab** right inside the pause/side menu showing progress, Gamerscore, and unlocked status;
- Full persistence across sessions and updates, plus achievement banner support for the new integrated **PC Version**.

For touchscreen combat, v1.5 also adds a configurable **`Y+B`** combo button and up to **400%** camera sensitivity. Cheat codes are not included in v1.5 (we focused on stability, DLCs, achievements, and the PC port), but we are keeping them on our roadmap for a future update.
```

---

## #162 — `Cpu core usage on decoding fmv movies` (EN)
**Autor:** `@eugene2010a-afk`

```markdown
Hi @eugene2010a-afk! Yes — this is fixed in **Zandatsu v1.5**.

Previously, CRI Mana's multi-threaded `.usm` decoder performed thousands of short semaphore/event handoffs per second that went straight into futex sleep, causing the Android CPU governor to downclock during FMVs. In **v1.5**, the runtime automatically activates a targeted micro-spin during active FMV playback, keeping frame pacing smooth and eliminating cutscene stutter without extra battery drain during normal gameplay.

Please try **v1.5** and let us know how cutscenes run on your device!
```

---

## #163 — `zandatsu` (EN)
**Autor:** `@kaizhelin513-glitch`

```markdown
Hi @kaizhelin513-glitch! It looks like this issue was submitted without a description.

Could you please share:
1. Your device model and Android version;
2. The Zandatsu version you are using (we recommend updating to **v1.5**);
3. What happened and, if it is a bug/crash, attach the `.zip` generated by **More → Export logs**.

Thanks!
```

---

## #164 — `helio g90t` (Mali-G76 MC4 / Android 11 / Vulkan 1.1) (EN)
**Autor:** `@ahmed2007younse2007-lab` · **Dispositivo:** Redmi Note 8 Pro (`begonia`, Helio G90T / Mali-G76 MC4, Android 11)

```markdown
Hi @ahmed2007younse2007-lab! Thank you for uploading the complete diagnostic logs.

Looking at your logs, this is unfortunately a **hardware/OS driver limitation** on the Redmi Note 8 Pro running Android 11:
- The stock Mali-G76 driver on Android 11 only exposes **Vulkan 1.1.131** (missing Vulkan 1.3 features required by the Native/Renut renderer), which forces fallback to the legacy Xenia backend where the older Mali driver hits `VK_ERROR_DEVICE_LOST` / out-of-memory after ~45–60 seconds.
- Custom PanVK drivers require **Android 12+ (API 31+)** swapchain/AHardwareBuffer support, so forcing them on Android 11 causes a black screen.

In **Zandatsu v1.5**, we added a clearer warning in the launcher when a device only exposes Vulkan < 1.3 so this limitation is communicated upfront. If you ever run a custom Android 12+/13+ ROM with updated Vulkan 1.3 drivers on `begonia`, or test the new **PC Version** tab (which uses DXVK Native), feel free to report back!
```

---

## #165 — `[Performance] 1.4.1 Zandatsu version - Audio stuttering and frame drops / slowdowns on Snapdragon 8 Elite devices` (EN)
**Autor:** `@Eol8` · **Dispositivos:** Redmagic 10 Pro, Odin 3 Max (Snapdragon 8 Elite / Adreno 830)

```markdown
Hi @Eol8! Thank you for the detailed report on Snapdragon 8 Elite devices.

Two root causes behind the slowdowns and audio stuttering on 8 Elite have been fixed in **Zandatsu v1.5**:
1. **Audio thread core pinning removed:** Previously, Wwise audio threads were pinned to what the runtime assumed were LITTLE cores (`swordman_audio_little_cores`). On Oryon / Snapdragon 8 Elite's modern heterogeneous topology (no classic low-power LITTLE cluster), that pinning was counterproductive and caused audio underruns.
2. **CRI Mana FMV / wait-spin fix:** Automatic wait-spin during FMV decoding eliminates cutscene micro-stutters and audio desyncs.

Additionally, **v1.5** integrates the **Steam PC Version** directly in the launcher (running via DFDRecomp + DXVK Native with all DLCs included), which runs very smoothly on high-end Snapdragon chips. Please test **v1.5** and share your logs if any slowdown remains!
```

---

## #166 — `[Bug] Native crash & Black screen (0 FPS) after R-03 Monsoon boss fight cutscene` (EN)
**Autor:** `@k33284334-netizen` · **Dispositivo:** iQOO Z5 (Snapdragon 778G / Adreno 642L / Turnip)

```markdown
Hi @k33284334-netizen! Thank you for the super detailed crash report and logcat.

Your logs caught a real native bug: `Unhandled signal 11 at address 0x70` inside `CriManaDecodeTh` during the teardown/transition right after the R-03 Monsoon cutscene, caused by a stale/released `XEvent` handle being dereferenced when the decoder thread wakes up during scene transition.

In **Zandatsu v1.5**, we added a kernel-level guard (`patches/0195`) for stale `XEvent` / `XObject` handles and fixed the CRI Mana FMV scheduling/teardown path. Please update to **v1.5** (installing directly over v1.4.1 preserves your save right at R-03) and let us know if you can get past the Monsoon transition cleanly!
```

---

## #167 — `Prueba de GPU: Mali-G57 MC2 (INFINIX Infinix X6850)` (ES)
**Autor:** `@joaquinruiz17112001-cmd` · **Dispositivo:** Infinix X6850 (Helio G99 / Mali-G57 MC2)

```markdown
¡Hola @joaquinruiz17112001-cmd! Muchas gracias por enviar el diagnóstico de tu **Mali-G57 MC2 (r54p1, Vulkan 1.3.303)**.

Todas las pruebas de GPU (`bc_decode`, `viewport_scissor`, `clear_loadop`, `pipelines`) pasaron correctamente, lo que confirma que tu dispositivo es totalmente compatible con el renderizador nativo (Renut).

Te recomendamos actualizar a **Zandatsu v1.5** (puedes instalarlo directamente encima sin perder tus partidas guardadas), que trae correcciones de rendimiento en cinemáticas, mejoras de audio, sistema completo de logros, controles compactos en menús y la nueva pestaña **Versión PC**. ¡Cualquier novedad, avísanos!
```

---

## #168 — `cheats cod e` (EN)
**Autor:** `@Zonemo001`

```markdown
Hi @Zonemo001! Thanks for the suggestion.

Built-in cheat codes are not included in **Zandatsu v1.5** (this release focused on DLC support, the full in-game achievements system, cutscene/audio/crash fixes, compact controls, and integrating the Steam PC Version), but we are keeping cheats in mind for a future update.

*(Tip: on the integrated **PC Version**, the classic Konami Code on the Title Screen works natively to unlock Chapter Select, Very Hard / Revengeance difficulties, and the Jetstream Sam & Blade Wolf DLC stories!)*
```

---

## #169 — `Launch the app directly into the game? (without the need for a shortcut).` (EN)
**Autor:** `@brenotomaz-eng`

```markdown
Hi @brenotomaz-eng! Thank you for the kind words and the suggestion.

We added this feature in **Zandatsu v1.5**! You can now enable **Launch directly into game** in the app settings so opening Zandatsu jumps straight into the game without needing a separate home-screen shortcut (and you can still return to the launcher anytime from the in-game menu).
```

---

## #170 — `Cutscenes lag on Dimensity 7300 / Mali-G615 even at 360p, shadows and bloom off` (EN)
**Autor:** `@aliubai069-commits` · **Dispositivo:** Tecno Pova Curve 5G (Dimensity 7300 / Mali-G615 MC2)

```markdown
Hi @aliubai069-commits! Great observation — the fact that cutscenes still lagged at 360p with shadows and bloom disabled confirmed it wasn't a GPU bottleneck at all.

The root cause was CPU/futex scheduling inside the CRI Mana `.usm` video decoder (~6,400 semaphore/event handoffs per second sleeping on futex and causing the CPU governor to downclock during FMVs).

In **Zandatsu v1.5**, we fixed this with an automatic micro-spin during active FMV playback, plus improved audio thread scheduling. You can turn your resolution and effects back up — please test **v1.5** on your Dimensity 7300 and let us know how cutscenes run now!
```

---

## #171 — `portrait issue` (EN)
**Autor:** `@jcsemira111`

```markdown
Hi @jcsemira111! Good news — this is now implemented in **Zandatsu v1.5**.

When playing in **portrait orientation**, the game screen is now aligned to the **top part of the display**, leaving the lower half clean for your touch controls without overlapping the gameplay area. Please update to **v1.5** and let us know how it looks on your device!
```

---

## #172 — `[Crash] Unhandled signal 11 at address 0x38 after ev6050.usm cutscene on Android 17 (Dimensity 9400 / Mali-G925)` (EN)
**Autor:** `@youxieli5-max` · **Dispositivo:** OPPO Find X8 (Dimensity 9400 / Mali-G925 / Android 17)

```markdown
Hi @youxieli5-max! Thank you for attaching the log archive from your OPPO Find X8.

Your log showed two related issues right after `ev6050.usm`: a guest null-pointer read (`0x0000000C` / native `0x38`) during post-cutscene thread teardown when `swordman_job_serial` was active, along with stale `XEvent` handle access.

In **Zandatsu v1.5**, we added a stale `XEvent`/`XObject` kernel guard (`patches/0195`), fixed FMV transition timing in CRI Mana, and hardened the `JobSerialGuard` automatic fallback. Please update to **v1.5** (installing over v1.4.1 keeps your saves intact) and let us know if the `ev6050.usm` transition now completes cleanly!
```

---

## #173 — `Prueba de GPU: Mali-G615 MC2 (OPPO CPH2625)` (ES)
**Autor:** `@irvingmedinarodriguez1-boop` · **Dispositivo:** OPPO CPH2625 (Dimensity 7300 / Mali-G615 MC2)

```markdown
¡Hola @irvingmedinarodriguez1-boop! Muchas gracias por enviar el diagnóstico de tu **Mali-G615 MC2 (r44p1, Vulkan 1.3.247)**.

Todas las pruebas de GPU pasaron correctamente, confirmando total compatibilidad con el renderizador nativo (Renut).

Te recomendamos actualizar a **Zandatsu v1.5** (se instala directamente encima sin borrar tus partidas): además de mejoras generales, **v1.5 corrige específicamente el lag en cinemáticas (`.usm`) en Dimensity 7300 / Mali-G615**, agrega el sistema completo de logros, controles compactos en menús y la nueva pestaña **Versión PC**. ¡Gracias por contribuir!
```

---

## #175 — `13` (ES / EN)
**Autor:** `@28luismanuel28-dev`

```markdown
¡Hola @28luismanuel28-dev! Parece que esta issue fue creada sin descripción.

Si estás reportando un problema o sugerencia, por favor indícanos:
1. Modelo de tu dispositivo y versión de Android;
2. Versión de Zandatsu (recomendamos actualizar a **v1.5**);
3. Qué ocurrió y, si es un error/cierre, adjunta el `.zip` generado en **Más → Exportar logs**.

*(Hi! This issue appears to have no description. Please share your device model, Android version, Zandatsu version, and logs from More → Export logs if you are reporting a bug.)*
```
