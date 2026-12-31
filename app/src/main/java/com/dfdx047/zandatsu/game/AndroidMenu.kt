// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.game

import com.dfdx047.zandatsu.data.renutLabel
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dfdx047.zandatsu.R
import com.dfdx047.zandatsu.data.AppLog
import com.dfdx047.zandatsu.data.ButtonBadge
import com.dfdx047.zandatsu.data.ControlStyle
import com.dfdx047.zandatsu.data.Directional
import com.dfdx047.zandatsu.data.DisplayRates
import com.dfdx047.zandatsu.data.FrameMode
import com.dfdx047.zandatsu.data.GameConfig
import com.dfdx047.zandatsu.data.InternalResolution
import com.dfdx047.zandatsu.data.LauncherPrefs
import com.dfdx047.zandatsu.data.RenutValidated
import com.dfdx047.zandatsu.data.TouchMode
import com.dfdx047.zandatsu.data.cvars
import com.dfdx047.zandatsu.data.frameMode
import com.dfdx047.zandatsu.data.withFrameMode
import com.dfdx047.zandatsu.data.chosenRenutPreset
import com.dfdx047.zandatsu.data.withRenutPreset
import com.dfdx047.zandatsu.ui.theme.LogoStyle
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Menu do jogo do Zandatsu (Android), painel lateral no tema da launcher. Abre-se com o Back (o botao do Odin e de outros
 * portateis, o botao/gesto de voltar do telemovel), com Back + Start no comando, com o botao
 * de pausa ou com a engrenagem por cima do jogo, e usa-se igual por toque e por comando: LB/RB mudam de aba, cima/baixo escolhem a linha, esquerda/direita mudam o
 * valor, A escolhe, B fecha. Cada mudanca vai logo para o jogo (cvars ao vivo) e fica no
 * mgr.toml; as que so valem depois de reiniciar dizem-no.
 */

// ------------------------------------------------------------------ linhas

sealed class MenuItem {
    abstract val label: String
    open val help: String? = null
    open val restart: Boolean = false
    val selectable: Boolean get() = this !is MHeader && this !is MInfo
}

class MHeader(override val label: String) : MenuItem()
class MInfo(override val label: String) : MenuItem()

class MToggle(
    override val label: String,
    override val help: String?,
    val value: Boolean,
    override val restart: Boolean = false,
    val onSet: (Boolean) -> Unit,
) : MenuItem()

class MChoice(
    override val label: String,
    override val help: String?,
    val options: List<String>,
    val index: Int,
    override val restart: Boolean = false,
    val onSet: (Int) -> Unit,
) : MenuItem()

/** Valor numerico em passos (esquerda/direita), mostrado ja formatado. */
class MStep(
    override val label: String,
    override val help: String?,
    val text: String,
    val onStep: (Int) -> Unit,
) : MenuItem()

class MAction(
    override val label: String,
    override val help: String?,
    val actionText: String,
    val danger: Boolean = false,
    val run: () -> Unit,
) : MenuItem()

// --------------------------------------------------------------- navegacao

/** Estado da navegacao (aba, linha) e o que fazem as teclas do comando. */
class MenuController {
    var tab by mutableIntStateOf(0)
    var row by mutableIntStateOf(-1)
    var tabCount = 1
    var items: List<MenuItem> = emptyList()
    var onClose: () -> Unit = {}
    /** Comando fisico ligado: o painel mostra as teclas (LB/RB, A, B). */
    var padConnected by mutableStateOf(false)

    private val main = Handler(Looper.getMainLooper())
    private var heldDir = 0
    private val repeat = object : Runnable {
        override fun run() {
            if (heldDir == 0) return
            direction(heldDir)
            main.postDelayed(this, REPEAT_MS)
        }
    }

    fun open(tabIndex: Int) {
        tab = tabIndex.coerceIn(0, (tabCount - 1).coerceAtLeast(0))
        row = -1
    }

    fun ensureRow() {
        if (items.getOrNull(row)?.selectable != true) {
            row = items.indexOfFirst { it.selectable }
        }
    }

    fun selectTab(i: Int) {
        if (i == tab) return
        tab = i
        row = -1
    }

    private fun changeTab(d: Int) = selectTab((tab + d + tabCount) % tabCount)

    private fun move(d: Int) {
        var i = row
        while (true) {
            i += d
            if (i < 0 || i >= items.size) return
            if (items[i].selectable) {
                row = i
                return
            }
        }
    }

    fun adjust(d: Int) {
        when (val it = items.getOrNull(row)) {
            is MToggle -> it.onSet(!it.value)
            is MChoice -> if (it.options.isNotEmpty()) it.onSet((it.index + d + it.options.size) % it.options.size)
            is MStep -> it.onStep(d)
            else -> return
        }
    }

    fun activate() {
        when (val it = items.getOrNull(row)) {
            is MAction -> it.run()
            is MToggle, is MChoice -> adjust(1)
            else -> Unit
        }
    }

    private fun direction(d: Int) {
        when (d) {
            DIR_UP -> move(-1)
            DIR_DOWN -> move(1)
            DIR_LEFT -> adjust(-1)
            DIR_RIGHT -> adjust(1)
        }
    }

    /** Tecla premida com o menu aberto. Devolve true se a consumiu. */
    fun onKeyDown(code: Int): Boolean {
        if (KeyEvent.isGamepadButton(code)) padConnected = true
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> direction(DIR_UP)
            KeyEvent.KEYCODE_DPAD_DOWN -> direction(DIR_DOWN)
            KeyEvent.KEYCODE_DPAD_LEFT -> direction(DIR_LEFT)
            KeyEvent.KEYCODE_DPAD_RIGHT -> direction(DIR_RIGHT)
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2 -> changeTab(-1)
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2 -> changeTab(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> activate()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_MODE -> close()
            else -> return KeyEvent.isGamepadButton(code)
        }
        return true
    }

    fun close() {
        stopRepeat()
        onClose()
    }

    /** Analogico esquerdo / cruz (eixos HAT): com repeticao enquanto se segura. */
    fun onMotion(ev: MotionEvent) {
        val hx = ev.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val sx = ev.getAxisValue(MotionEvent.AXIS_X)
        val sy = ev.getAxisValue(MotionEvent.AXIS_Y)
        val x = if (abs(hx) > 0.5f) hx else sx
        val y = if (abs(hy) > 0.5f) hy else sy
        val d = when {
            abs(y) >= 0.6f && abs(y) >= abs(x) -> if (y < 0) DIR_UP else DIR_DOWN
            abs(x) >= 0.6f -> if (x < 0) DIR_LEFT else DIR_RIGHT
            else -> 0
        }
        if (d == heldDir) return
        stopRepeat()
        heldDir = d
        if (d != 0) {
            direction(d)
            main.postDelayed(repeat, FIRST_REPEAT_MS)
        }
    }

    fun stopRepeat() {
        heldDir = 0
        main.removeCallbacks(repeat)
    }

    private companion object {
        const val DIR_UP = 1
        const val DIR_DOWN = 2
        const val DIR_LEFT = 3
        const val DIR_RIGHT = 4
        const val FIRST_REPEAT_MS = 380L
        const val REPEAT_MS = 120L
    }
}

// ------------------------------------------------------------------ opcoes

/** O que o menu mostra e muda: as opcoes do jogo (cvars) e as dos controles por toque. */
class MenuModel(private val context: Context, private val prefs: LauncherPrefs, private val actions: InGameActions) {
    private var cfg by mutableStateOf(GameConfig.load())
    /** Cvars ao vivo que o launcher nao guarda (posicao do contador de FPS). */
    private val live = mutableStateMapOf<String, String>()
    private var touchMode by mutableStateOf(prefs.touchMode)
    private var directional by mutableStateOf(prefs.directional)
    private var style by mutableStateOf(prefs.controlStyle)
    private var badge by mutableStateOf(prefs.buttonBadge)
    private var opacity by mutableFloatStateOf(prefs.touchOpacity)
    private var haptics by mutableStateOf(prefs.touchHaptics)
    private var bladeToggle by mutableStateOf(prefs.bladeToggle)
    private var stickSprint by mutableStateOf(prefs.stickSprint)
    private var sprintToggle by mutableStateOf(prefs.sprintToggle)
    private var invertBladeSwipe by mutableStateOf(prefs.invertBladeSwipe)
    private var touchCameraDelta by mutableStateOf(prefs.touchCameraDelta)
    private var touchCameraSensitivity by mutableFloatStateOf(prefs.touchCameraSensitivity)
    private var pauseMenus by mutableStateOf(prefs.pauseOnMenus)
    private var hideOverlayButtons by mutableStateOf(prefs.hideOverlayButtons)
    private var pcHudLevel by mutableIntStateOf(com.dfdx047.zandatsu.pc.PcGame.perfHudLevel(context))
    private var pcCutsceneBtn by mutableStateOf(com.dfdx047.zandatsu.pc.PcGame.cutsceneButton(context))
    private var pcCompactMenu by mutableStateOf(com.dfdx047.zandatsu.pc.PcGame.compactMenuControls(context))
    private var achSummary by mutableStateOf<com.dfdx047.zandatsu.data.AchievementsSummary?>(null)
    private var confirmExit by mutableStateOf(false)

    private fun s(id: Int) = context.getString(id)
    private fun s(id: Int, vararg args: Any) = context.getString(id, *args)

    /** Ao abrir: le o que esta no jogo agora. */
    fun refresh() {
        // Garante que qualquer gravacao pendente no executor serial ja terminou antes de reler o mgr.toml.
        runCatching { SAVE_EXECUTOR.submit {}.get() }
        cfg = GameConfig.load()
        for (k in LIVE_CVARS) live[k] = NativeGameState.getCvar(k)
        touchMode = prefs.touchMode
        directional = prefs.directional
        style = prefs.controlStyle
        badge = prefs.buttonBadge
        opacity = prefs.touchOpacity
        haptics = prefs.touchHaptics
        bladeToggle = prefs.bladeToggle
        stickSprint = prefs.stickSprint
        sprintToggle = prefs.sprintToggle
        invertBladeSwipe = prefs.invertBladeSwipe
        touchCameraDelta = prefs.touchCameraDelta
        touchCameraSensitivity = prefs.touchCameraSensitivity
        pauseMenus = prefs.pauseOnMenus
        hideOverlayButtons = prefs.hideOverlayButtons
        if (actions.pcMode) {
            pcHudLevel = com.dfdx047.zandatsu.pc.PcGame.perfHudLevel(context)
            pcCutsceneBtn = com.dfdx047.zandatsu.pc.PcGame.cutsceneButton(context)
            pcCompactMenu = com.dfdx047.zandatsu.pc.PcGame.compactMenuControls(context)
        }
        Thread({
            val s = runCatching { com.dfdx047.zandatsu.data.AchievementsRepo.load(context) }.getOrNull()
            Handler(Looper.getMainLooper()).post { achSummary = s }
        }, "ZandatsuMenuAch").apply { isDaemon = true }.start()
        confirmExit = false
        selfTestRefused = false
        AppLog.i("menu", "aberto")
    }

    private fun set(next: GameConfig, cvars: Map<String, String>) {
        cfg = next
        val nativeCvars = cvars.filterKeys { it !in APP_ONLY_KEYS }
        if (nativeCvars.isNotEmpty()) {
            val ok = NativeGameState.setCvars(nativeCvars, persist = false)
            AppLog.i("menu", "cvars ${nativeCvars.entries.joinToString { "${it.key}=${it.value}" }}" + if (ok) "" else " (falhou)")
        }
        SAVE_EXECUTOR.execute { GameConfig.save(next) }
    }

    /** Opcoes so do app (volume, modo seguro): ficam no mgr.toml para o launcher. */
    private fun saveAppOnly(next: GameConfig) {
        cfg = next
        SAVE_EXECUTOR.execute { GameConfig.save(next) }
    }

    private fun setLive(name: String, value: String) {
        live[name] = value
        NativeGameState.setCvars(mapOf(name to value))
    }

    private fun appearance() = actions.applyAppearance()

    val tabs: List<String>
        get() = listOf(
            s(R.string.menu_tab_pause),
            s(R.string.menu_tab_video),
            s(R.string.tab_controls),
            s(R.string.tab_achievements),
            s(R.string.menu_tab_system),
        )

    /** Indice da aba dos controles (a engrenagem abre nela). */
    val controlsTab = 2

    // 12/11 (painel lateral): abas, so o que se muda com o jogo a correr (+ Conquistas na v1.5).
    fun items(tab: Int): List<MenuItem> = when (tab) {
        0 -> pauseItems()
        1 -> if (actions.pcMode) pcVideoItems() else (videoItems() + effectItems())
        2 -> controlItems()
        3 -> achievementItems()
        else -> systemItems()
    }

    private fun pcVideoItems(): List<MenuItem> {
        val list = ArrayList<MenuItem>()
        list += choice(
            s(R.string.pc_hud_title), null,
            listOf(
                0 to s(R.string.fps_meter_off),
                1 to s(R.string.fps_meter_simple),
                2 to s(R.string.fps_meter_full),
            ),
            pcHudLevel,
        ) { v ->
            pcHudLevel = v
            com.dfdx047.zandatsu.pc.PcGame.setPerfHudLevel(context, v)
            appearance()
        }
        list += MToggle(s(R.string.pc_cutscene_btn_title), s(R.string.pc_cutscene_btn_sub), pcCutsceneBtn) { v ->
            pcCutsceneBtn = v
            com.dfdx047.zandatsu.pc.PcGame.setCutsceneButton(context, v)
            appearance()
        }
        list += MToggle(s(R.string.pc_compact_menu_ctl_title), s(R.string.pc_compact_menu_ctl_sub), pcCompactMenu) { v ->
            pcCompactMenu = v
            com.dfdx047.zandatsu.pc.PcGame.setCompactMenuControls(context, v)
            appearance()
        }
        list += MInfo(s(R.string.pc_menu_launcher_note))
        return list
    }

    private fun achievementItems(): List<MenuItem> {
        val list = ArrayList<MenuItem>()
        val sum = achSummary
        if (sum == null) {
            list += MInfo(s(R.string.achievements_loading))
            return list
        }
        if (sum.items.isEmpty()) {
            list += MInfo(s(R.string.achievements_empty))
            return list
        }
        list += MHeader(
            s(
                R.string.achievements_progress_pct_sub,
                sum.unlockedCount,
                sum.totalCount,
                sum.percent,
                sum.unlockedScore,
                sum.totalScore,
            ),
        )
        list += MToggle(s(R.string.achievements_notify_toggle), s(R.string.achievements_notify_toggle_sub), prefs.achievementsNotify) { v ->
            prefs.achievementsNotify = v
        }
        list += MToggle(s(R.string.achievements_sound_toggle), s(R.string.achievements_sound_toggle_sub), prefs.achievementsSound) { v ->
            prefs.achievementsSound = v
        }
        val unlocked = sum.items.filter { it.unlocked }
        if (unlocked.isNotEmpty()) {
            list += MHeader(s(R.string.achievements_filter_unlocked, unlocked.size))
            for (a in unlocked) {
                list += MInfo("✓ ${a.label} (${a.gamerscore} G) — ${a.description}")
            }
        }
        val locked = sum.items.filter { !it.unlocked }
        if (locked.isNotEmpty()) {
            list += MHeader(s(R.string.achievements_filter_locked, locked.size))
            for (a in locked) {
                val title = if (a.isSecret) s(R.string.achievements_secret_title) else a.label
                val desc = if (a.isSecret) "" else " — ${a.unachieved.ifBlank { a.description }}"
                list += MInfo("○ $title (${a.gamerscore} G)$desc")
            }
        }
        return list
    }

    private fun <T> choice(
        label: String, help: String?, options: List<Pair<T, String>>, current: T,
        restart: Boolean = false, onSet: (T) -> Unit,
    ): MChoice {
        val i = options.indexOfFirst { it.first == current }.coerceAtLeast(0)
        return MChoice(label, help, options.map { it.second }, i, restart) { k -> onSet(options[k].first) }
    }

    private fun exitItem() = MAction(
        s(R.string.ingame_exit),
        s(R.string.menu_exit_help),
        if (confirmExit) s(R.string.menu_exit_confirm_action) else s(R.string.menu_exit_action),
        danger = true,
    ) {
        if (confirmExit) actions.exitToLauncher() else confirmExit = true
    }

    private fun pauseItems(): List<MenuItem> {
        val c = cfg
        return listOf(
            MAction(s(R.string.ingame_resume), null, s(R.string.menu_go)) { actions.resume() },
            MAction(s(R.string.settings_touch_edit), s(R.string.menu_edit_help), s(R.string.menu_open)) { actions.openEditor() },
            MStep(s(R.string.settings_volume), null, "${c.volume}%") { d ->
                val next = (c.volume + d * 10).coerceIn(0, 100)
                NativeGameState.setVolume(next)
                saveAppOnly(c.copy(volume = next))
            },
            MToggle(s(R.string.settings_vibration), null, c.vibration) { v ->
                set(c.copy(vibration = v), mapOf("vibration" to v.toString()))
            },
            MHeader(s(R.string.menu_session)),
            exitItem(),
        )
    }

    private fun pct(x: Double) = "${(x * 100).roundToInt()}%"

    private fun videoItems(): List<MenuItem> {
        val c = cfg
        val list = ArrayList<MenuItem>()
        if (c.useRenut) return renutVideoItems(c)
        list += choice(
            s(R.string.settings_resolution), s(R.string.perf_resolution_sub),
            com.dfdx047.zandatsu.data.XENOS_RESOLUTIONS.map { it to it.label }, c.resolution, restart = true,
        ) { v ->
            set(
                c.copy(resolution = v, resolutionScreen = false),
                mapOf(
                    "draw_resolution_scale_x" to "${v.scale}",
                    "draw_resolution_scale_y" to "${v.scale}",
                    "draw_resolution_percent" to "${v.percent}",
                ),
            )
        }
        list += frameRateItems(c)
        if (c.useRenut) list += choice(
            s(R.string.perf_zerofg), s(R.string.perf_zerofg_sub),
            listOf(
                "off" to s(R.string.off),
                "reallyzero" to "ReallyZero",
                "zero" to "Zero",
            ),
            c.zerofgMode,
        ) { v ->
            val next = c.copy(zerofgMode = v)
            set(next, mapOf("swordman_zerofg_mode" to v))
            if (v != "off" && next.frameRate == 60 && DisplayRates.supports120(context)) {
                actions.setDisplayRate(120)
            }
        }
        list += fpsMeterItem(c)
        if (c.showFps) {
            list += choice(
                s(R.string.menu_fps_position), null,
                listOf(
                    "top-left" to s(R.string.menu_pos_top_left),
                    "top-right" to s(R.string.menu_pos_top_right),
                    "bottom-left" to s(R.string.menu_pos_bottom_left),
                    "bottom-right" to s(R.string.menu_pos_bottom_right),
                ),
                live["debug_overlay_position"]?.ifEmpty { null } ?: "top-left",
            ) { v -> setLive("debug_overlay_position", v) }
        }
        list += aspectItem(c)
        list += MHeader(s(R.string.settings_filter))
        list += filterItems(c, quality = true)
        list += choice(
            s(R.string.settings_aa), null,
            listOf("none" to s(R.string.off), "fxaa" to "FXAA", "fxaa_extreme" to "FXAA Extreme"), c.fxaa,
        ) { v -> set(c.copy(fxaa = v), mapOf("swap_post_effect" to v)) }
        list += choice(
            s(R.string.settings_aniso), null,
            listOf(-1 to s(R.string.aniso_game), 1 to "1x", 2 to "2x", 3 to "4x", 4 to "8x", 5 to "16x"), c.anisotropic,
        ) { v -> set(c.copy(anisotropic = v), mapOf("anisotropic_override" to "$v")) }
        return list
    }

    /** Filtro da imagem final e nitidez, no Xenia e no Renut (renut/0019); o modo do FSR so no Xenia. */
    private fun filterItems(c: GameConfig, quality: Boolean): List<MenuItem> {
        val list = ArrayList<MenuItem>()
        list += choice(
            s(R.string.settings_filter), s(R.string.settings_filter_sub),
            listOf("bilinear" to "Bilinear", "cas" to "AMD CAS", "fsr" to "AMD FSR 1", "sgsr" to "SGSR 1"), c.presentEffect,
        ) { v -> set(c.copy(presentEffect = v), mapOf("present_effect" to v)) }
        if (c.presentEffect == "fsr") {
            if (quality) list += choice(
                s(R.string.settings_fsr_mode), s(R.string.settings_fsr_mode_sub),
                listOf(
                    "auto" to s(R.string.fsr_native),
                    "quality" to s(R.string.fsr_quality),
                    "balanced" to s(R.string.fsr_balanced),
                    "performance" to s(R.string.fsr_performance),
                    "ultra_performance" to s(R.string.fsr_ultra),
                ),
                c.fsrQuality,
            ) { v -> set(c.copy(fsrQuality = v), mapOf("present_fsr_quality_mode" to v)) }
            val sharp = ((2.0 - c.fsrSharpness) / 2.0).coerceIn(0.0, 1.0)
            list += MStep(s(R.string.settings_fsr_sharpness), null, pct(sharp)) { d ->
                val next = (sharp + d * 0.1).coerceIn(0.0, 1.0)
                val red = 2.0 - next * 2.0
                set(c.copy(fsrSharpness = red), mapOf("present_fsr_sharpness_reduction" to num(red)))
            }
        }
        if (c.presentEffect == "cas") {
            list += MStep(s(R.string.settings_cas_sharpness), null, pct(c.casSharpness)) { d ->
                val next = (c.casSharpness + d * 0.1).coerceIn(0.0, 1.0)
                set(c.copy(casSharpness = next), mapOf("present_cas_additional_sharpness" to num(next)))
            }
        }
        return list
    }

    /** Medidor de FPS (SDK 0185): desligado / simples (so o FPS do jogo) / completo. */
    private fun fpsMeterItem(c: GameConfig): MenuItem = choice(
        s(R.string.settings_show_fps), s(R.string.fps_meter_sub),
        listOf(0 to s(R.string.fps_meter_off), 1 to s(R.string.fps_meter_simple), 2 to s(R.string.fps_meter_full)),
        c.fpsLevel,
    ) { v ->
        val next = c.withFpsLevel(v)
        set(next, mapOf("debug_overlay" to next.showFps.toString(), "debug_overlay_detail" to next.fpsDetail))
    }

    /**
     * Limite de FPS. 30 = hack (jogo a 60, 1 frame desenhado em 2: dbz3_frameskip, no Xenia e no Renut, patch
     * renut/0023); 120 interpolado (patch 0092 / renut/0025, experimental) so com tela de 120 Hz.
     */
    private fun frameRateItems(c: GameConfig): List<MenuItem> {
        val list = ArrayList<MenuItem>()
        val has120 = DisplayRates.supports120(context)
        val modes = buildList {
            add(FrameMode.FPS30 to s(R.string.perf_fps_30_hack))
            add(FrameMode.FPS60 to "60 FPS")
            if (has120) add(FrameMode.FPS120_INTERP to s(R.string.perf_fps_120_interp))
        }
        val current = if (c.frameMode == FrameMode.FPS120_INTERP && !has120) FrameMode.FPS60 else c.frameMode
        list += choice(
            s(R.string.perf_frame_rate), s(R.string.perf_frame_rate_sub), modes, current,
        ) { v ->
            set(c.withFrameMode(v), v.cvars())
            actions.setDisplayRate(v.outputHz)
        }
        when (current) {
            FrameMode.FPS30 -> list += MInfo(s(R.string.perf_fps_30_note))
            FrameMode.FPS120_INTERP -> {
                list += MInfo(s(R.string.perf_fps_120_interp_note))
                if (c.resolution >= InternalResolution.P1440) {
                    list += MInfo(context.getString(R.string.perf_fps_120_heat_2k, c.resolution.label))
                }
            }
            else -> Unit
        }
        return list
    }

    /** Renut: resolucao (540p a 4K), FPS na tela, filtro (FSR/CAS) e anisotropico; o resto e do Xenia. */
    /**
     * Proporcao (12/11): 16:9 / esticar ao vivo; o Ultrawide e um interruptor a parte (so no Renut, numa tela mais larga
     * que 16:9; vale no proximo arranque).
     */
    private fun aspectItem(c: GameConfig): List<MenuItem> {
        val reason = when {
            !c.useRenut -> s(R.string.aspect_ws_needs_renut)
            !DisplayRates.isWiderThan16x9(context) -> s(R.string.aspect_ws_screen_169)
            else -> null
        }
        val ultrawide = c.aspect == "widescreen" && reason == null
        val items = ArrayList<MenuItem>()
        if (!ultrawide) {
            items += choice(
                s(R.string.settings_aspect_mode), s(R.string.aspect_mode_sub),
                listOf("original" to s(R.string.aspect_original), "stretch" to s(R.string.aspect_stretch)),
                if (c.aspect == "stretch") "stretch" else "original",
            ) { v -> applyAspect(c.copy(aspect = v)) }
        }
        items += MToggle(
            s(R.string.aspect_widescreen, ratioLabel()), reason ?: s(R.string.aspect_ultrawide_sub, ratioLabel()), ultrawide,
            restart = true,
        ) { on ->
            if (reason == null) applyAspect(c.copy(aspect = if (on) "widescreen" else "original"))
        }
        return items
    }

    private fun applyAspect(next: GameConfig) =
        set(next, mapOf("present_letterbox" to (next.effectiveAspect != "stretch").toString(), "swordman_aspect" to next.effectiveAspect))

    private fun ratioLabel(): String = com.dfdx047.zandatsu.data.ScreenInfo.let { if (it.long == 0) it.init(context); it.ratioLabel() }

    /**
     * Predefinicao do Renut (como na launcher), ao vivo: so as cvars que mudam. A do audio nos nucleos pequenos so
     * vale no proximo arranque (fica gravada).
     */
    private fun presetItem(c: GameConfig): MChoice {
        val names = mapOf(
            com.dfdx047.zandatsu.data.RenutPreset.MINIMUM to s(R.string.preset_minimum),
            com.dfdx047.zandatsu.data.RenutPreset.LOW to s(R.string.preset_light),
            com.dfdx047.zandatsu.data.RenutPreset.MEDIUM to s(R.string.preset_balanced),
            com.dfdx047.zandatsu.data.RenutPreset.HIGH to s(R.string.preset_high),
            com.dfdx047.zandatsu.data.RenutPreset.ULTRA to s(R.string.preset_ultra),
        )
        val current = c.chosenRenutPreset()
        val options: List<Pair<com.dfdx047.zandatsu.data.RenutPreset?, String>> =
            names.map { it.key to it.value } + if (current == null) listOf(null to s(R.string.menu_preset_custom)) else emptyList()
        return choice(s(R.string.preset_title), s(R.string.preset_sub), options, current) { p ->
            if (p == null) return@choice
            val next = c.withRenutPreset(p)
            val before = c.toToml()
            val changed = next.toToml().filter { (k, v) -> before[k] != v }.mapValues { it.value.toString() }
            set(next, changed)
        }
    }

    private fun renutVideoItems(c: GameConfig): List<MenuItem> {
        val list = ArrayList<MenuItem>()
        if (RenutValidated.PRESETS) list += presetItem(c)
        val screen = com.dfdx047.zandatsu.data.ScreenInfo
        list += MToggle(
            s(R.string.resolution_screen),
            context.getString(R.string.resolution_screen_sub, screen.long, screen.short, screen.matchedResolution().renutLabel),
            c.resolutionScreen,
        ) { on ->
            val next = if (on) c.copy(resolutionScreen = true, resolution = screen.matchedResolution()) else c.copy(resolutionScreen = false)
            set(next, mapOf("sa2_render_height_handheld" to "${next.renutHeight}"))
        }
        list += choice(
            s(R.string.settings_resolution), s(R.string.renut_resolution_sub),
            com.dfdx047.zandatsu.data.RENUT_RESOLUTIONS.map { it to it.renutLabel },
            if (c.resolution in com.dfdx047.zandatsu.data.RENUT_RESOLUTIONS) c.resolution else InternalResolution.P720,
        ) { v ->
            val next = c.copy(resolution = v, resolutionScreen = false)
            set(next, mapOf("sa2_render_height_handheld" to "${next.renutHeight}"))
        }
        list += MInfo(s(R.string.renut_res_experimental))
        list += frameRateItems(c)
        if (c.useRenut) list += choice(
            s(R.string.perf_zerofg), s(R.string.perf_zerofg_sub),
            listOf(
                "off" to s(R.string.off),
                "reallyzero" to "ReallyZero",
                "zero" to "Zero",
            ),
            c.zerofgMode,
        ) { v ->
            val next = c.copy(zerofgMode = v)
            set(next, mapOf("swordman_zerofg_mode" to v))
            if (v != "off" && next.frameRate == 60 && DisplayRates.supports120(context)) {
                actions.setDisplayRate(120)
            }
        }
        list += fpsMeterItem(c)
        list += aspectItem(c)
        list += MHeader(s(R.string.settings_filter))
        list += filterItems(c, quality = false)
        list += choice(
            s(R.string.settings_aniso), null,
            listOf(-1 to s(R.string.aniso_game), 2 to "2x", 3 to "4x", 4 to "8x", 5 to "16x"),
            if (c.anisotropic <= 1) -1 else c.anisotropic,
        ) { v ->
            val next = c.copy(anisotropic = v)
            set(next, mapOf("renut_anisotropic_filtering" to next.toToml().getValue("renut_anisotropic_filtering").toString()))
        }
        return list
    }

    /** No Renut: as sombras e o brilho, ao vivo (o volume e a vibracao estao na aba Pausa). */
    private fun effectItems(): List<MenuItem> {
        val c = cfg
        if (!c.useRenut) return emptyList()
        return listOfNotNull(
            MHeader(s(R.string.perf_effects_title)).takeIf { RenutValidated.PRESETS },
            choice(
                s(R.string.q_shadows), s(R.string.renut_shadows_sub),
                listOf(true to s(R.string.q_high), false to s(R.string.q_off)), c.renutShadows,
            ) { v -> set(c.copy(renutShadows = v), mapOf("swordman_renut_shadows" to v.toString())) }
                .takeIf { RenutValidated.SHADOWS },
            choice(
                s(R.string.renut_bloom), s(R.string.renut_bloom_sub),
                listOf(true to s(R.string.on), false to s(R.string.off)), c.renutBloom,
            ) { v -> set(c.copy(renutBloom = v), mapOf("swordman_renut_bloom" to v.toString())) }
                .takeIf { RenutValidated.BLOOM },
        )
    }

    private fun controlItems(): List<MenuItem> {
        val list = ArrayList<MenuItem>()
        list += MAction(s(R.string.settings_touch_edit), s(R.string.menu_edit_help), s(R.string.menu_open)) { actions.openEditor() }
        list += choice(
            s(R.string.settings_touch), s(R.string.settings_touch_mode_sub),
            listOf(
                TouchMode.AUTO to s(R.string.touch_mode_auto),
                TouchMode.ON to s(R.string.touch_mode_on),
                TouchMode.OFF to s(R.string.touch_mode_off),
            ),
            touchMode,
        ) { v ->
            touchMode = v
            prefs.touchMode = v
            AppLog.i("menu", "controles na tela: ${v.key}")
            appearance()
        }
        if (touchMode == TouchMode.OFF) list += MInfo(s(R.string.menu_touch_off_note))
        list += choice(
            s(R.string.ingame_directional), s(R.string.settings_directional_sub),
            listOf(Directional.STICK to s(R.string.directional_stick), Directional.DPAD to s(R.string.directional_dpad)),
            directional,
        ) { v ->
            directional = v
            prefs.directional = v
            appearance()
        }
        list += choice(
            s(R.string.settings_touch_style), null,
            listOf(
                ControlStyle.GAME to s(R.string.ctl_style_classic),
                ControlStyle.SCIFI to s(R.string.ctl_style_scifi),
                ControlStyle.XBOX to "Xbox",
                ControlStyle.PLAYSTATION to "PlayStation",
                ControlStyle.NINTENDO to "Nintendo",
            ),
            style,
        ) { v ->
            style = v
            prefs.controlStyle = v
            appearance()
        }
        if (style.iconic) {
            list += choice(
                s(R.string.ingame_badge), null,
                listOf(
                    ButtonBadge.XBOX to "Xbox",
                    ButtonBadge.PLAYSTATION to "PlayStation",
                    ButtonBadge.NINTENDO to "Nintendo",
                    ButtonBadge.NONE to s(R.string.badge_none),
                ),
                badge,
            ) { v ->
                badge = v
                prefs.buttonBadge = v
                appearance()
            }
        }
        list += MStep(s(R.string.settings_touch_opacity), null, "${(opacity * 100).roundToInt()}%") { d ->
            val next = ((opacity * 10).roundToInt() + d).coerceIn(1, 10) / 10f
            opacity = next
            prefs.touchOpacity = next
            appearance()
        }
        list += choice(
            s(R.string.settings_blade_mode), s(R.string.settings_blade_mode_sub),
            listOf(true to s(R.string.blade_toggle), false to s(R.string.blade_hold)),
            bladeToggle,
        ) { v ->
            bladeToggle = v
            prefs.bladeToggle = v
            appearance()
        }
        list += MToggle(s(R.string.settings_invert_blade_swipe), s(R.string.settings_invert_blade_swipe_sub), invertBladeSwipe) { v ->
            invertBladeSwipe = v
            prefs.invertBladeSwipe = v
            appearance()
        }
        list += MToggle(s(R.string.settings_stick_sprint), s(R.string.settings_stick_sprint_sub), stickSprint) { v ->
            stickSprint = v
            prefs.stickSprint = v
            appearance()
        }
        list += MToggle(s(R.string.settings_sprint_toggle), s(R.string.settings_sprint_toggle_sub), sprintToggle) { v ->
            sprintToggle = v
            prefs.sprintToggle = v
            appearance()
        }
        list += choice(
            s(R.string.settings_camera_mode), s(R.string.settings_camera_mode_sub),
            listOf(false to s(R.string.camera_mode_stick), true to s(R.string.camera_mode_delta)),
            touchCameraDelta,
        ) { v ->
            touchCameraDelta = v
            prefs.touchCameraDelta = v
            appearance()
        }
        list += MStep(s(R.string.settings_camera_sens), null, "${(touchCameraSensitivity * 100).roundToInt()}%") { d ->
            val next = ((touchCameraSensitivity * 10).roundToInt() + d).coerceIn(3, 40) / 10f
            touchCameraSensitivity = next
            prefs.touchCameraSensitivity = next
            appearance()
        }
        list += MToggle(s(R.string.settings_touch_haptics), null, haptics) { v ->
            haptics = v
            prefs.touchHaptics = v
            appearance()
        }
        list += MToggle(s(R.string.settings_pause_menus), s(R.string.settings_pause_menus_sub), pauseMenus) { v ->
            pauseMenus = v
            prefs.pauseOnMenus = v
            appearance()
        }
        list += MToggle(s(R.string.settings_hide_overlay_buttons), s(R.string.settings_hide_overlay_buttons_sub), hideOverlayButtons) { v ->
            hideOverlayButtons = v
            prefs.hideOverlayButtons = v
            appearance()
        }
        val c = cfg
        list += MStep(s(R.string.settings_deadzone), null, pct(c.deadzone)) { d ->
            val next = (c.deadzone + d * 0.05).coerceIn(0.0, 0.5)
            set(
                c.copy(deadzone = next),
                mapOf("left_stick_deadzone_percentage" to num(next), "right_stick_deadzone_percentage" to num(next)),
            )
        }
        return list
    }

    private var selfTestRefused by mutableStateOf(false)
    private var exportStatus by mutableStateOf<String?>(null)

    private fun debugItems(): List<MenuItem> {
        val c = cfg
        return listOfNotNull(
            MHeader(s(R.string.tab_debug)),
            MAction(s(R.string.menu_selftest), s(R.string.menu_selftest_help), s(R.string.menu_go)) {
                selfTestRefused = !actions.startSelfTest()
            },
            if (selfTestRefused) MInfo(s(R.string.menu_selftest_refused)) else null,
            MAction(s(R.string.ingame_capture), s(R.string.menu_capture_help), s(R.string.menu_go)) {
                actions.captureFrames()
                actions.resume()
            },
            minimapTestItem(c),
            MToggle(s(R.string.settings_verbose_log), s(R.string.settings_verbose_log_sub), c.verboseLog) { v ->
                set(c.copy(verboseLog = v), mapOf("log_level" to if (v) "debug" else "info"))
            },
        )
    }

    /**
     * renut/0036 (03/11, minimapa da POCO X7 Pro, Mali-G720): o recorte do minimapa nas Mali, ao vivo e sem gravar,
     * para o testador comparar os modos num APK so. "off" = sem o passe por scissor (o mapa vai a tela inteira).
     */
    private fun minimapTestItem(c: GameConfig): MenuItem? {
        if (!c.useRenut || !com.dfdx047.zandatsu.drivers.DriverRepository.isMali(probe = false)) return null
        val current = if (live["swordman_renut_scissor_pass"] == "false") "off"
        else live["swordman_renut_scissor_area"].orEmpty().ifEmpty { "exact" }
        return choice(
            s(R.string.menu_minimap_test), s(R.string.menu_minimap_test_help),
            listOf(
                "exact" to s(R.string.minimap_exact),
                "16" to s(R.string.minimap_16),
                "64" to s(R.string.minimap_64),
                "full" to s(R.string.minimap_full),
                "off" to s(R.string.off),
            ),
            current,
        ) { v ->
            val cvars = if (v == "off") mapOf("swordman_renut_scissor_pass" to "false", "swordman_renut_scissor_area" to "exact")
            else mapOf("swordman_renut_scissor_pass" to "auto", "swordman_renut_scissor_area" to v)
            live.putAll(cvars)
            val ok = NativeGameState.setCvars(cvars, persist = false)
            AppLog.i("menu", "minimapa (teste): $v" + if (ok) "" else " (falhou)")
        }
    }

    private fun systemItems(): List<MenuItem> = listOfNotNull(
        MAction(s(R.string.export_logs), s(R.string.menu_export_logs_help), s(R.string.menu_go)) {
            exportStatus = s(R.string.menu_exporting)
            Thread {
                val name = try {
                    com.dfdx047.zandatsu.data.LogExporter.export(context)
                } catch (e: Exception) {
                    AppLog.e("menu", "exportar logs falhou", e)
                    null
                }
                exportStatus = if (name != null) "Download/$name" else s(R.string.menu_save_failed)
            }.start()
        },
        exportStatus?.let { MInfo(it) },
        MInfo(s(R.string.err_dialog_discord_help)),
    ) + debugItems()

    private fun num(x: Double): String = String.format(java.util.Locale.ROOT, "%.4f", x)

    private companion object {
        val SAVE_EXECUTOR: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor()
        val LIVE_CVARS = listOf("debug_overlay_position", "swordman_renut_scissor_pass", "swordman_renut_scissor_area")
        val APP_ONLY_KEYS = setOf(
            "swordman_renut_preset",
            "swordman_aspect_choice",
            "swordman_job_serial_choice",
            "swordman_resolution_screen",
            "swordman_renderer_choice",
        )
    }
}

// --------------------------------------------------------------------- ecra

/*
 * 12/11: painel lateral (antes era um quadro no meio da tela). Abre-se da direita, no tema da launcher (claro,
 * escuro ou Material You), 4 abas com icone; a ajuda da linha escolhida aparece por baixo dela (o rodape fixo
 * tapava a ultima linha da lista). Tocar fora do painel fecha o menu.
 */
@Composable
fun AndroidGameMenu(model: MenuModel, controller: MenuController) {
    val tabs = model.tabs
    controller.tabCount = tabs.size
    val items = model.items(controller.tab)
    SideEffect {
        controller.items = items
        controller.ensureRow()
    }
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    LaunchedEffect(controller.tab, controller.row) {
        if (controller.row >= 0) listState.animateScrollToItem((controller.row - 2).coerceAtLeast(0))
    }
    val shown = remember { MutableTransitionState(false) }.apply { targetState = true }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panelWidth = minOf(380.dp, maxWidth * 0.92f)
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { controller.close() },
        )
        AnimatedVisibility(
            visibleState = shown,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(tween(180)) { it / 2 } + fadeIn(tween(180)),
        ) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .width(panelWidth)
                    .clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp))
                    .background(scheme.surface)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)),
            ) {
                MenuHeader(controller)
                MenuTabs(tabs, controller)
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                LazyColumn(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    itemsIndexed(items) { i, item ->
                        MenuRow(
                            item,
                            selected = i == controller.row,
                            onClick = {
                                controller.row = i
                                controller.activate()
                            },
                            onAdjust = { d ->
                                controller.row = i
                                controller.adjust(d)
                            },
                        )
                    }
                }
                if (controller.padConnected) {
                    Text(
                        androidx.compose.ui.res.stringResource(R.string.menu_hints),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.surfaceContainer)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuHeader(controller: MenuController) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 3.dp, height = 16.dp).background(scheme.primary))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text("ZANDATSU", style = LogoStyle.copy(fontSize = 14.sp, letterSpacing = 3.sp), color = scheme.onSurface)
            Text(
                androidx.compose.ui.res.stringResource(R.string.ingame_paused),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { controller.close() }) {
            Icon(
                Icons.Filled.Close,
                contentDescription = androidx.compose.ui.res.stringResource(R.string.ingame_resume),
                tint = scheme.onSurfaceVariant,
            )
        }
    }
}

private val TAB_ICONS = listOf(Icons.Filled.Pause, Icons.Filled.Tune, Icons.Filled.SportsEsports, Icons.Filled.EmojiEvents, Icons.Filled.Settings)

@Composable
private fun MenuTabs(tabs: List<String>, controller: MenuController) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (controller.padConnected) PadHint("LB")
        tabs.forEachIndexed { i, t ->
            val on = i == controller.tab
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) scheme.secondaryContainer else Color.Transparent)
                    .clickable { controller.selectTab(i) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    TAB_ICONS.getOrElse(i) { Icons.Filled.Settings },
                    contentDescription = null,
                    tint = if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    t,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (on) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (controller.padConnected) PadHint("RB")
    }
}

@Composable
private fun PadHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

@Composable
private fun MenuRow(item: MenuItem, selected: Boolean, onClick: () -> Unit, onAdjust: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    when (item) {
        is MHeader -> Text(
            item.label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.primary,
            modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp),
        )
        is MInfo -> Text(
            item.label,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
        else -> {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) scheme.secondaryContainer else Color.Transparent)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    when (item) {
                        is MToggle -> TogglePill(item.value)
                        is MChoice -> Stepper(item.options.getOrElse(item.index) { "-" }, onAdjust)
                        is MStep -> Stepper(item.text, onAdjust)
                        is MAction -> Text(
                            item.actionText,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (item.danger) scheme.error else scheme.primary,
                        )
                        else -> Unit
                    }
                }
                val help = if (selected) {
                    listOfNotNull(
                        item.help,
                        if (item.restart) androidx.compose.ui.res.stringResource(R.string.menu_restart_needed) else null,
                    ).joinToString(" ")
                } else if (item.restart) {
                    androidx.compose.ui.res.stringResource(R.string.menu_restart_badge)
                } else {
                    ""
                }
                if (help.isNotEmpty()) {
                    Text(
                        help,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) scheme.onSecondaryContainer.copy(alpha = 0.8f) else scheme.tertiary,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TogglePill(on: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(width = 40.dp, height = 22.dp)
            .clip(RoundedCornerShape(50))
            .background(if (on) scheme.primary else scheme.surfaceVariant)
            .border(1.dp, if (on) scheme.primary else scheme.outline, RoundedCornerShape(50))
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(if (on) scheme.onPrimary else scheme.outline),
        )
    }
}

@Composable
private fun Stepper(value: String, onAdjust: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft) { onAdjust(-1) }
        Text(
            value,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(min = 64.dp, max = 140.dp).padding(horizontal = 2.dp),
        )
        Arrow(Icons.AutoMirrored.Filled.KeyboardArrowRight) { onAdjust(1) }
    }
}

@Composable
private fun Arrow(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(
        Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}
