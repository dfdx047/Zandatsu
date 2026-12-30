// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.game

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.dfdx047.zandatsu.R
import com.dfdx047.zandatsu.controls.ControlAction
import com.dfdx047.zandatsu.controls.ControlElement
import com.dfdx047.zandatsu.controls.ControlLayoutStore
import com.dfdx047.zandatsu.controls.LayoutKind
import com.dfdx047.zandatsu.controls.MacroStep
import com.dfdx047.zandatsu.controls.PadInput
import com.dfdx047.zandatsu.data.AppPaths
import com.dfdx047.zandatsu.data.DarkMode
import com.dfdx047.zandatsu.data.GameConfig
import com.dfdx047.zandatsu.data.LauncherPrefs
import com.dfdx047.zandatsu.data.ThemeMode
import com.dfdx047.zandatsu.data.TouchMode
import com.dfdx047.zandatsu.ui.theme.SwordManTheme
import org.libsdl.app.SwordManPad

/**
 * Controles por toque dentro do jogo:
 *  - TouchControlsView por cima da superficie do SDL, com tres layouts (combate, menus e
 *    comando completo), trocados pelo botao de troca (e sozinhos quando o runtime souber
 *    se o jogo esta em combate ou num menu);
 *  - modo Automatico / Ligado / Desligado (no automatico aparecem ao tocar na
 *    tela e somem quando se usa um comando fisico);
 *  - engrenagem (canto de cima a esquerda): menu dos controles e editor;
 *  - pause (em cima, ao centro): opcoes do jogo por toque (ex-menu rapido do PC);
 *  - com qualquer menu aberto o jogo fica pausado.
 *
 * Chamado pelo GameActivity (Java) nos eventos do ciclo de vida e de input.
 */
class GameOverlay @JvmOverloads constructor(
    private val activity: Activity,
    override val pcMode: Boolean = false,
    private val host: ViewGroup? = null,
) : InputManager.InputDeviceListener, InGameActions {
    private val prefs = LauncherPrefs(activity)
    private val engine = HelperEngine()
    private val main = Handler(Looper.getMainLooper())
    private val startedAt = SystemClock.uptimeMillis()
    private var view: TouchControlsView? = null
    private var gear: ImageView? = null
    private var pauseButton: ImageView? = null
    private var layoutButton: ImageView? = null
    private var perfHud: PerfHudView? = null
    private var cutsceneBar: View? = null
    private var achievementToast: AchievementToastView? = null
    private var compose: ComposeView? = null
    var onMenuChanged: ((Boolean) -> Unit)? = null
    var onPcPulse: ((String, Int) -> Unit)? = null
    var onPcPerfStats: ((FloatArray) -> Boolean)? = null
    var onPcUiMode: (() -> Int)? = null
    var onPcPollAchievements: (() -> String)? = null
    var pcDriverLabel: String = "Sistema"
    private var pcUiMode: Int = 0
    private var cutsceneMenuOverride: Boolean = false
    private var achTotalCount: Int = 50
    private var achUnlockedCount: Int = 0

    private val pcModePoll = object : Runnable {
        override fun run() {
            if (!pcMode) return
            val next = onPcUiMode?.invoke() ?: pcUiMode
            if (next != pcUiMode) {
                pcUiMode = next
                if (pcUiMode != 1) cutsceneMenuOverride = false
                inBattle = (pcUiMode == 2)
                view?.let {
                    it.releaseAll()
                    it.layout = currentLayout()
                }
                updateVisibility()
            }
            main.postDelayed(this, 180L)
        }
    }

    private val achPoll = object : Runnable {
        override fun run() {
            if (pcMode) {
                val rawPc = runCatching { onPcPollAchievements?.invoke().orEmpty() }.getOrDefault("")
                if (rawPc.length > 2) {
                    runCatching {
                        val arr = org.json.JSONArray(rawPc)
                        for (i in 0 until arr.length()) {
                            val code = arr.optString(i, "").trim()
                            if (code.isNotEmpty()) {
                                val pretty = code.removePrefix("ACH_")
                                    .replace('_', ' ')
                                    .lowercase(java.util.Locale.ROOT)
                                    .split(' ')
                                    .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                                showAchievementUnlocked(
                                    title = pretty,
                                    subtitle = code,
                                    gamerscore = 0,
                                    progressText = "PC",
                                    iconFile = null,
                                )
                            }
                        }
                    }
                }
            } else {
                val raw = NativeGameState.pollAchievementsJson()
                if (raw.length > 2) {
                    runCatching {
                        val arr = org.json.JSONArray(raw)
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            achUnlockedCount++
                            val label = o.optString("label", "").ifBlank { "#${o.optInt("id")}" }
                            val score = o.optInt("score", 0)
                            val imageId = o.optInt("imageId", 0)
                            val progress = if (achTotalCount > 0) "$achUnlockedCount/$achTotalCount" else ""
                            showAchievementUnlocked(
                                title = label,
                                subtitle = o.optString("desc", ""),
                                gamerscore = score,
                                progressText = progress,
                                iconFile = com.dfdx047.zandatsu.data.AchievementsRepo.iconFileFor(imageId),
                            )
                        }
                    }
                }
            }
            main.postDelayed(this, 400L)
        }
    }

    fun isPcMenuMode(): Boolean = pcMode && (pcUiMode == 0 || (pcUiMode == 1 && cutsceneMenuOverride))
    fun isPcCutsceneMode(): Boolean = pcMode && pcUiMode == 1 && !cutsceneMenuOverride

    fun touchOwnsPoint(x: Float, y: Float): Boolean {
        val hitButton = listOfNotNull(gear, pauseButton, layoutButton, cutsceneBar).any { b ->
            if (b.visibility != View.VISIBLE) return@any false
            val loc = IntArray(2)
            b.getLocationInWindow(loc)
            x >= loc[0] && x <= loc[0] + b.width && y >= loc[1] && y <= loc[1] + b.height
        }
        return hitButton || (view?.ownsPoint(x, y) == true)
    }

    fun showAchievementUnlocked(
        title: String,
        subtitle: String = "",
        gamerscore: Int = 0,
        progressText: String = "",
        iconFile: java.io.File? = null,
    ) {
        val toast = achievementToast ?: return
        val notify = prefs.achievementsNotify
        val sound = prefs.achievementsSound
        if (!notify && !sound) return
        val vol = (GameConfig.load().volume / 100f).coerceIn(0.15f, 1.0f)
        toast.enqueue(
            AchievementToastView.ToastData(
                title = title,
                subtitle = subtitle,
                gamerscore = gamerscore,
                progressText = progressText,
                iconFile = iconFile,
            ),
            notifyVisual = notify,
            playSound = sound,
            soundVolume = vol,
        )
    }

    private fun attach(v: View, lp: ViewGroup.LayoutParams) {
        if (host != null) host.addView(v, lp) else activity.addContentView(v, lp)
    }
    private val owner = OverlayOwner()
    private val screen = mutableStateOf(InGameScreen.CLOSED)
    /** Menu do jogo do Android (AndroidMenu.kt): navegacao e opcoes. */
    private val menuController = MenuController()
    private val menuModel by lazy { MenuModel(activity, prefs, this) }
    private val inputManager = activity.getSystemService(Context.INPUT_SERVICE) as InputManager
    /** Teste automatico pelo PC (tools/autotest.sh). */
    private val autoPilot = AutoPilot(
        activity,
        press = { input ->
            engine.press("autopilot", com.dfdx047.zandatsu.controls.ControlAction.Sequence(
                listOf(com.dfdx047.zandatsu.controls.MacroStep(setOf(input), 6)), holdLast = false))
        },
        selfTest = { startSelfTest() },
        captureFrames = { captureFrames() },
        sequence = { steps ->
            engine.press("autopilot", com.dfdx047.zandatsu.controls.ControlAction.Sequence(steps, holdLast = false))
        },
    ).also { it.register() }

    /** Modo automatico: os controles estao a mostra (ultimo input foi toque). */
    private var autoShown = true
    /** Layout de combate (o de omissao: tambem serve nos menus, A confirma e B volta). */
    private var inBattle = true
    /** Comando completo (tem prioridade sobre o combate e os menus). */
    private var onMap = false

    private val attachRunnable = Runnable { attachPad() }
    private var gpuStats: GpuStatsSampler? = null

    /** ADPF (lição do ARMSX2): o sistema sabe o ritmo de quadros que as threads do jogo precisam. */
    private var adpf: AdpfHint? = null

    fun onCreate() {
        AppPaths.init(activity)
        // NativeActivity (PcGameActivity) nao e ComponentActivity: o WindowRecomposer do Compose
        // sobe ate a root view (host) para procurar ViewTreeLifecycleOwner e SavedStateRegistryOwner.
        host?.let { root ->
            root.setViewTreeLifecycleOwner(owner)
            root.setViewTreeSavedStateRegistryOwner(owner)
        }
        try {
            val fps = GameConfig.load().frameRate
            adpf = AdpfHint(activity, if (fps == 30) 33_333_333L else 16_666_667L).also { it.start() }
        } catch (_: Throwable) {
        }
        if (GameConfig.load().perfLogging) {
            val f = java.io.File(AppPaths.logsDir, "gpu_stats.log")
            f.delete()
            gpuStats = GpuStatsSampler(f)
            val ctl = java.io.File(AppPaths.logsDir, "controles.log")
            ctl.delete()
            val fmt = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.ROOT)
            engine.diag = { line ->
                try {
                    ctl.appendText(fmt.format(java.util.Date()) + " " + line + "\n")
                } catch (_: Exception) {
                }
            }
        }
        engine.pauseQuickMenu = prefs.pauseOnMenus
        engine.autoSwitch = prefs.touchAutoSwitch
        // Volume escolhido no launcher (o ganho e global: pode ir antes de o audio arrancar).
        NativeGameState.setVolume(GameConfig.load().volume)
        engine.onBattleChanged = { battle ->
            inBattle = battle
            view?.let {
                it.releaseAll()
                it.layout = currentLayout()
            }
        }
        engine.onLeftGame = {
            view?.stopBlade()
            view?.stopSprint()
        }
        // O motor corre sempre (pausa, luta/menus), mesmo com os controles desligados.
        main.postDelayed(attachRunnable, 2500)
        val density = activity.resources.displayMetrics.density

        val v = TouchControlsView(activity).apply {
            listener = object : TouchControlsView.Listener {
                override fun onPress(element: ControlElement) {
                    // O botao "menu" (Back + Start) abre o menu do Android.
                    val a = element.action
                    if (a is ControlAction.Press && a.inputs == setOf(PadInput.BACK, PadInput.START)) {
                        openMenuAt(0)
                        return
                    }
                    ensurePad()
                    engine.press(element.id, element.action)
                }

                override fun onRelease(element: ControlElement) = engine.releaseElement(element.id)

                override fun onStick(right: Boolean, x: Float, y: Float) {
                    ensurePad()
                    if (right) engine.setLook(x, y) else engine.setStick(x, y)
                }

                override fun onStickSprint(active: Boolean) {
                    ensurePad()
                    engine.setStickSprint(active)
                }

                override fun onLookTap(element: ControlElement) {
                    ensurePad()
                    engine.tapR3()
                }

                override fun onDpad(element: ControlElement, inputs: Set<PadInput>) {
                    ensurePad()
                    engine.setDpad(element.id, inputs)
                }
            }
        }
        view = v
        autoShown = !physicalPadConnected()
        if (pcMode) inBattle = false
        applyAppearance()
        attach(
            v,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        // Engrenagem (canto de cima a esquerda): menu dos controles.
        val g = roundButton(R.drawable.ic_btn_menu, R.string.ingame_title) { openMenuAt(menuModel.controlsTab) }
        gear = g
        attach(
            g,
            FrameLayout.LayoutParams((40 * density).toInt(), (40 * density).toInt(), Gravity.TOP or Gravity.START).apply {
                leftMargin = (14 * density).toInt()
                topMargin = (10 * density).toInt()
            },
        )
        // Pause (em cima, ao centro): opcoes do jogo.
        val pb = roundButton(R.drawable.ic_btn_pause, R.string.port_menu_title) { openMenuAt(0) }
        pauseButton = pb
        attach(
            pb,
            FrameLayout.LayoutParams((40 * density).toInt(), (40 * density).toInt(), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = (10 * density).toInt()
            },
        )

        // Trocar a mao entre os layouts (ao lado da engrenagem): combate -> menus -> comando
        // completo -> combate. Se o runtime souber o estado do jogo, a troca automatica
        // seguinte volta a mandar.
        val lb = roundButton(R.drawable.ic_btn_layout, R.string.ingame_switch_layout) {
            when (currentLayoutKind()) {
                LayoutKind.GAMEPLAY -> {
                    inBattle = false
                    onMap = false
                }
                LayoutKind.MENU -> {
                    inBattle = false
                    onMap = true
                }
                LayoutKind.FULL -> {
                    inBattle = true
                    onMap = false
                }
            }
            engine.noteManualLayout(inBattle)
            com.dfdx047.zandatsu.data.AppLog.i("controls", "botao de troca -> " + currentLayoutKind().name)
            engine.diag?.invoke("botao de troca -> " + currentLayoutKind().name)
            view?.let {
                it.releaseAll()
                it.layout = currentLayout()
            }
        }
        layoutButton = lb
        attach(
            lb,
            FrameLayout.LayoutParams((40 * density).toInt(), (40 * density).toInt(), Gravity.TOP or Gravity.START).apply {
                leftMargin = (64 * density).toInt()
                topMargin = (10 * density).toInt()
            },
        )

        if (pcMode) {
            // HUD de desempenho ao vivo do PC (topo direito).
            val hud = PerfHudView(activity, pcDriverLabel) { out -> onPcPerfStats?.invoke(out) ?: false }.apply {
                level = com.dfdx047.zandatsu.pc.PcGame.perfHudLevel(activity)
            }
            perfHud = hud
            attach(
                hud,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                    rightMargin = (12 * density).toInt()
                    topMargin = (10 * density).toInt()
                },
            )
            // Botao discreto START durante cutscenes no PC.
            val cs = android.widget.TextView(activity).apply {
                text = "START"
                setTextColor(Color.parseColor("#FFD27A"))
                textSize = 11f
                setPadding((12 * density).toInt(), (6 * density).toInt(), (12 * density).toInt(), (6 * density).toInt())
                background = GradientDrawable().apply {
                    cornerRadius = 14f * density
                    setColor(Color.argb(150, 14, 18, 24))
                    setStroke((1f * density).toInt(), Color.argb(160, 255, 210, 122))
                }
                setOnClickListener {
                    onPcPulse?.invoke("START", 120)
                    // Ao pausar cutscene no touch, mostra imediatamente o D-pad + A/B compactos
                    // e libera toque/swipe na tela para navegar ate "Pular" (Skip) sem depender
                    // apenas do flag nativo de pausa.
                    cutsceneMenuOverride = !cutsceneMenuOverride
                    if (cutsceneMenuOverride) {
                        inBattle = false
                        onMap = false
                        view?.let { v ->
                            v.releaseAll()
                            v.layout = currentLayout()
                        }
                    }
                    updateVisibility()
                }
                visibility = View.GONE
            }
            cutsceneBar = cs
            attach(
                cs,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                    rightMargin = (16 * density).toInt()
                    bottomMargin = (16 * density).toInt()
                },
            )
            main.postDelayed(pcModePoll, 500L)
        }

        // Banner animado de conquistas in-game (v1.5, nao rouba foco nem bloqueia toque).
        val toast = AchievementToastView(activity)
        achievementToast = toast
        attach(
            toast,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        Thread({
            runCatching {
                val summary = com.dfdx047.zandatsu.data.AchievementsRepo.load(activity)
                if (summary.totalCount > 0) {
                    achTotalCount = summary.totalCount
                    achUnlockedCount = summary.unlockedCount
                }
            }
        }, "ZandatsuAchInit").apply { isDaemon = true }.start()
        main.postDelayed(achPoll, 1500L)

        // Menus (Compose), escondidos ate um dos botoes ser tocado.
        val c = ComposeView(activity).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val dark = if (screen.value == InGameScreen.MENU) prefs.darkMode else DarkMode.DARK
                SwordManTheme(themeMode = prefs.themeMode, darkMode = dark) {
                    InGameOverlay(screen.value, prefs, this@GameOverlay, menuModel, menuController)
                }
            }
            visibility = View.GONE
        }
        attach(
            c,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        compose = c

        inputManager.registerInputDeviceListener(this, main)
        updateVisibility()
    }

    private fun roundButton(icon: Int, description: Int, onClick: () -> Unit): ImageView {
        val density = activity.resources.displayMetrics.density
        return ImageView(activity).apply {
            setImageResource(icon)
            setColorFilter(Color.parseColor("#FFD27A"))
            val pad = (9 * density).toInt()
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(60, 255, 255, 255))
                setStroke((1.5f * density).toInt(), Color.argb(140, 255, 243, 222))
            }
            alpha = prefs.touchOpacity.coerceAtLeast(0.4f)
            contentDescription = activity.getString(description)
            setOnClickListener { onClick() }
        }
    }

    /** Layout em uso (combate, menus ou comando completo), como o editor o gravou. */
    private fun currentLayout(): com.dfdx047.zandatsu.controls.ControlLayout =
        ControlLayoutStore.load(currentLayoutKind())

    override fun currentLayoutKind(): LayoutKind = when {
        onMap -> LayoutKind.FULL
        inBattle -> LayoutKind.GAMEPLAY
        else -> LayoutKind.MENU
    }

    private fun ensurePad() {
        if (!SwordManPad.isAttached() && SystemClock.uptimeMillis() - startedAt > 1500) attachPad()
    }

    private fun attachPad() {
        // Sempre ligado (mesmo sem controles na tela): e por ele que a vibracao do
        // jogo chega ao motor do aparelho quando o comando fisico nao tem motor.
        SwordManPad.attach()
        engine.start()
    }

    // ---------------------------------------------------- input (GameActivity)

    /**
     * Toque na tela com os controles escondidos no modo automatico: mostra-os e
     * consome esse toque (devolve true).
     */
    fun onScreenTouch(ev: MotionEvent): Boolean {
        if (ev.actionMasked != MotionEvent.ACTION_DOWN) return false
        if (prefs.touchMode != TouchMode.AUTO || isMenuOpen() || autoShown) return false
        autoShown = true
        ensurePad()
        updateVisibility()
        return true
    }

    /** Botao ou eixo de um comando fisico: no modo automatico esconde os controles da tela. */
    fun onPhysicalInput(event: InputEvent) {
        if (prefs.touchMode != TouchMode.AUTO || !autoShown) return
        val dev = event.device ?: return
        if (dev.isVirtual) return
        val s = event.source
        val pad = s and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            s and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
            s and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD
        if (!pad) return
        // Eixos: so um movimento a serio conta (sticks com drift e gatilhos com ruido
        // mandam eventos sem parar e escondiam os controles logo apos aparecerem).
        if (event is MotionEvent && STICK_AXES.none { kotlin.math.abs(event.getAxisValue(it)) > 0.5f }) return
        if (event is KeyEvent && (event.action != KeyEvent.ACTION_DOWN || event.keyCode == KeyEvent.KEYCODE_BACK)) return
        autoShown = false
        view?.releaseAll()
        updateVisibility()
    }

    // ---------------------------------------------------------------- menus

    fun isMenuOpen(): Boolean = screen.value != InGameScreen.CLOSED

    /** Botao Back com o jogo a correr: abre o menu. */
    fun openMenu() = openMenuAt(0)

    private fun openMenuAt(tab: Int) {
        menuModel.refresh()
        menuController.onClose = { resume() }
        menuController.padConnected = physicalPadConnected()
        menuController.open(tab)
        setScreen(InGameScreen.MENU)
    }

    /** Teclas Back + Start do comando ao mesmo tempo (com o menu fechado). */
    private val comboDown = HashSet<Int>()

    /**
     * Teclas do comando para o menu (GameActivity.dispatchKeyEvent): com o menu aberto as
     * pressoes sao do menu (as teclas soltas seguem para o jogo, que esta em pausa e assim
     * nao fica com nenhuma presa); com ele fechado, Back + Start abre-o. Devolve true se
     * consumiu o evento.
     */
    fun onMenuKeyEvent(e: KeyEvent): Boolean {
        val code = e.keyCode
        if (code == KeyEvent.KEYCODE_BACK) return false
        when (screen.value) {
            InGameScreen.MENU -> {
                if (e.action != KeyEvent.ACTION_DOWN) return false
                return menuController.onKeyDown(code)
            }
            InGameScreen.EDITOR -> return false
            InGameScreen.CLOSED -> Unit
        }
        if (code != KeyEvent.KEYCODE_BUTTON_SELECT && code != KeyEvent.KEYCODE_BUTTON_START) return false
        when (e.action) {
            KeyEvent.ACTION_DOWN -> {
                comboDown += code
                if (comboDown.size == 2) {
                    comboDown.clear()
                    openMenuAt(0)
                    return true
                }
            }
            KeyEvent.ACTION_UP -> comboDown -= code
        }
        return false
    }

    /** Analogico / cruz com o menu aberto. Devolve true se consumiu. */
    fun onMenuMotion(ev: MotionEvent): Boolean {
        if (screen.value != InGameScreen.MENU) return false
        val s = ev.source
        if (s and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK) return false
        menuController.onMotion(ev)
        return true
    }

    private fun setScreen(s: InGameScreen) {
        screen.value = s
        compose?.visibility = if (s == InGameScreen.CLOSED) View.GONE else View.VISIBLE
        if (s != InGameScreen.CLOSED) {
            view?.releaseAll()
        }
        updateVisibility()
        val pause = s != InGameScreen.CLOSED && prefs.pauseOnMenus
        onMenuChanged?.invoke(pause)
        engine.menuOpen = pause
        engine.start()
    }

    override fun resume() {
        menuController.stopRepeat()
        setScreen(InGameScreen.CLOSED)
    }

    /**
     * Volta ao launcher. O jogo corre no seu proprio processo (":game"): o runtime
     * recompilado nao se reinicia dentro do mesmo processo, por isso o processo do
     * jogo termina e o proximo "Jogar" comeca do zero.
     */
    override fun setDisplayRate(hz: Int) {
        (activity as? GameActivity)?.requestDisplayRate(hz)
    }

    override fun captureFrames() {
        try {
            java.io.File(AppPaths.appDir, "capture.req").writeText("2")
        } catch (e: Exception) {
            android.util.Log.w("swordman", "capture.req", e)
        }
    }

    private var selfTest: RenderSelfTest? = null

    override fun startSelfTest(): Boolean {
        val surface = GameActivity.gameSurface() ?: return false
        if (selfTest != null) return false
        setScreen(InGameScreen.CLOSED)
        // 22/10: a imagem congelada (replay do frame gravado) saia branca e o jogo caia (RP5 e
        // Cube). O autoteste corre ao vivo: cada estado medido A/B/A/B com o jogo a correr.
        // O modo congelado fica no codigo (RenderSelfTest(live = false)) para quando o replay
        // for corrigido.
        engine.freeze = false
        com.dfdx047.zandatsu.data.AppLog.i("selftest", "inicio (ao vivo)")
        selfTest = RenderSelfTest(activity, surface, live = true) {
            selfTest = null
            com.dfdx047.zandatsu.data.AppLog.i("selftest", "fim")
        }.also { it.start() }
        return true
    }

    override fun exitToLauncher() {
        setScreen(InGameScreen.CLOSED)
        NativeGameState.forceResume()
        NativeGameState.setCvars(mapOf("swordman_freeze_replay" to "false", "swordman_freeze_record" to "false"), persist = false)
        com.dfdx047.zandatsu.data.SessionState.markEnded(AppPaths.appDir)
        com.dfdx047.zandatsu.data.AppLog.i("game", "saida pelo menu")
        activity.startActivity(
            android.content.Intent(activity, com.dfdx047.zandatsu.LauncherActivity::class.java)
                .putExtra("from_game", true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        activity.finishAndRemoveTask()
        main.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 400)
    }

    override fun openEditor() = setScreen(InGameScreen.EDITOR)

    override fun closeEditor() {
        view?.layout = currentLayout()
        setScreen(InGameScreen.MENU)
    }

    override fun isInBattle(): Boolean = inBattle

    override fun applyAppearance() {
        val v = view ?: return
        v.layout = currentLayout()
        v.style = prefs.controlStyle
        v.directional = prefs.directional
        v.badge = prefs.buttonBadge
        v.globalOpacity = prefs.touchOpacity
        v.haptics = prefs.touchHaptics
        v.bladeToggle = prefs.bladeToggle
        v.stickSprint = prefs.stickSprint
        v.sprintToggle = prefs.sprintToggle
        v.invertBladeSwipe = prefs.invertBladeSwipe
        v.touchCameraDelta = prefs.touchCameraDelta
        v.touchCameraSensitivity = prefs.touchCameraSensitivity
        v.globalScale = prefs.touchScale
        engine.autoSwitch = prefs.touchAutoSwitch
        engine.pauseQuickMenu = prefs.pauseOnMenus
        engine.menuOpen = isMenuOpen() && prefs.pauseOnMenus
        val a = prefs.touchOpacity.coerceAtLeast(0.4f)
        gear?.alpha = a
        pauseButton?.alpha = a
        layoutButton?.alpha = a
        if (pcMode) {
            perfHud?.level = com.dfdx047.zandatsu.pc.PcGame.perfHudLevel(activity)
        }
        updateVisibility()
    }

    // ------------------------------------------------------------ ciclo de vida

    fun onResume() {
        engine.pauseQuickMenu = prefs.pauseOnMenus
        applyAppearance()
        if (SwordManPad.isAttached()) engine.start()
        gpuStats?.start()
        perfHud?.start()
    }

    fun onPause() {
        gpuStats?.stop()
        perfHud?.stop()
        view?.releaseAll()
        engine.stop()
    }

    fun onDestroy() {
        adpf?.stop()
        autoPilot.unregister()
        gpuStats?.stop()
        perfHud?.stop()
        achievementToast?.clear()
        NativeGameState.forceResume()
        main.removeCallbacks(attachRunnable)
        main.removeCallbacks(pcModePoll)
        main.removeCallbacks(achPoll)
        inputManager.unregisterInputDeviceListener(this)
        engine.release()
        SwordManPad.detach()
        owner.destroy()
        view = null
    }

    /** Back do Android com um menu aberto: volta um nivel. Devolve true se tratou. */
    fun onBackPressed(): Boolean = when (screen.value) {
        InGameScreen.EDITOR -> {
            closeEditor()
            true
        }
        InGameScreen.MENU -> {
            menuController.close()
            true
        }
        InGameScreen.CLOSED -> false
    }

    private fun isGamepad(d: InputDevice): Boolean =
        !d.isVirtual && (d.sources and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            d.sources and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK)

    private fun physicalPadConnected(): Boolean =
        InputDevice.getDeviceIds().any { id -> InputDevice.getDevice(id)?.let { isGamepad(it) } == true }

    private fun updateVisibility() {
        val v = view ?: return
        val menuOpen = isMenuOpen()
        val baseShow = !menuOpen && when (prefs.touchMode) {
            TouchMode.ON -> true
            TouchMode.OFF -> false
            TouchMode.AUTO -> autoShown
        }
        val show = if (pcMode) {
            when (pcUiMode) {
                1 -> baseShow && cutsceneMenuOverride  // Cutscene: esconde controles, mas mostra D-pad + A/B ao pausar pelo START
                0 -> baseShow && (onMap || com.dfdx047.zandatsu.pc.PcGame.compactMenuControls(activity))
                else -> baseShow
            }
        } else {
            baseShow
        }
        if (!show) v.releaseAll()
        v.visibility = if (show) View.VISIBLE else View.GONE
        val hideAll = prefs.hideOverlayButtons || android.system.Os.getenv("DF_HIDE_BUTTONS") == "1"
        val buttons = if (menuOpen || hideAll) View.GONE else View.VISIBLE
        gear?.visibility = buttons
        pauseButton?.visibility = buttons
        layoutButton?.visibility = if (show && !hideAll) View.VISIBLE else View.GONE
        cutsceneBar?.visibility = if (pcMode && !menuOpen && pcUiMode == 1 && com.dfdx047.zandatsu.pc.PcGame.cutsceneButton(activity)) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        // So um comando novo a serio esconde os controles (no automatico). Outros aparelhos
        // (teclados, sensores, o proprio ecra a re-enumerar) nao mexem: nas versoes antigas
        // estes eventos escondiam os controles sem eles voltarem.
        val d = InputDevice.getDevice(deviceId)
        if (prefs.touchMode == TouchMode.AUTO && d != null && isGamepad(d)) {
            com.dfdx047.zandatsu.data.AppLog.i("controls", "comando ligado: ${d.name} (controles da tela escondidos)")
            autoShown = false
            view?.releaseAll()
        }
        updateVisibility()
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        if (prefs.touchMode == TouchMode.AUTO && !physicalPadConnected()) {
            com.dfdx047.zandatsu.data.AppLog.i("controls", "comando desligado (controles da tela de volta)")
            autoShown = true
        }
        updateVisibility()
    }

    override fun onInputDeviceChanged(deviceId: Int) = Unit

    private companion object {
        val STICK_AXES = intArrayOf(
            MotionEvent.AXIS_X, MotionEvent.AXIS_Y, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ,
            MotionEvent.AXIS_HAT_X, MotionEvent.AXIS_HAT_Y, MotionEvent.AXIS_LTRIGGER,
            MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS, MotionEvent.AXIS_BRAKE,
        )
    }
}
