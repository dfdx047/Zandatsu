// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.game

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.dfdx047.zandatsu.controls.ControlAction
import com.dfdx047.zandatsu.controls.MacroStep
import com.dfdx047.zandatsu.controls.PadInput
import com.dfdx047.zandatsu.data.AppLog
import com.dfdx047.zandatsu.data.AppPaths
import java.io.File

/**
 * Teste automatico pelo PC (tools/autotest.sh), sem ninguem a mexer no aparelho:
 *
 *  - "rec-start" / "rec-stop": grava os botoes do comando fisico (o caminho do titulo ate ao
 *    gameplay) em <appdir>/autoplay.seq, com os tempos contados a partir dos primeiros frames.
 *  - "auto": repete o autoplay.seq, espera [SETTLE_MS] no gameplay e corre o autoteste do render
 *    (que no fim exporta o zip para Download, onde o script o vai buscar).
 *  - "press A" / "selftest" / "capture": um botao, so o autoteste, ou captura de frames (.dfc).
 *  - "seq LT:30 LT+X:6 LT:6": uma sequencia de passos "botoes:ticks" (60 Hz; botoes juntos com +), para
 *    segurar um botao e carregar outros por cima (Blade Mode: LT segurado, X/Y a cortar).
 *  - "axis N V MS": um eixo (analogicos, gatilhos) em V durante MS ms (Ninja Run: axis 1 -1 + axis 5 1).
 *  - "cvar nome=valor": muda uma cvar ao vivo, sem gravar (medicoes A/B: tools/fx-ab.sh).
 *  - "auto" com --ez capture true: captura 2 frames a meio da espera (mapa do frame).
 *  - "auto" com --ez attack true: golpes X/Y durante a espera e o autoteste (cena de luta).
 *
 * Comando: adb shell am broadcast -a com.dfdx047.zandatsu.CMD -p com.dfdx047.zandatsu --es cmd auto
 */
class AutoPilot(
    private val activity: Activity,
    private val press: (PadInput) -> Unit,
    private val selfTest: () -> Boolean,
    /** Captura de frames (.dfc) para o mapa do frame (render nativo, 22/10). */
    private val captureFrames: () -> Unit = {},
    /** Sequencia de passos (comando "seq"). */
    private val sequence: (List<MacroStep>) -> Unit = {},
) {
    private val main = Handler(Looper.getMainLooper())
    private val seqFile get() = File(AppPaths.appDir, "autoplay.seq")

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val cmd = intent.getStringExtra("cmd")?.trim() ?: return
            AppLog.i("autopilot", "comando: $cmd")
            NativeGameState.logLine("autopilot: $cmd")
            when {
                cmd == "rec-start" -> startRecording()
                cmd == "rec-stop" -> stopRecording()
                cmd == "auto" -> runAuto(intent.getIntExtra("settle", SETTLE_MS / 1000) * 1000L,
                    intent.getBooleanExtra("capture", false), intent.getBooleanExtra("attack", false))
                cmd == "capture" -> captureFrames()
                cmd == "selftest" -> selfTest()
                cmd.startsWith("press ") -> parse(cmd.substringAfter(' '))?.let(press)
                cmd.startsWith("seq ") -> parseSequence(cmd.substringAfter(' '))?.let(sequence)
                // "axis N V MS": eixo N do comando virtual (0 LX, 1 LY, 2 RX, 3 RY, 4 LT, 5 RT; -1..1, gatilhos -1 = solto)
                // em V durante MS ms, depois em repouso. O FORWARD do "press" e a cruz, nao o analogico.
                cmd.startsWith("axis ") -> cmd.split(' ').drop(1).mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 3 }?.let { (n, v, ms) ->
                    val axis = n.toInt()
                    val rest = if (axis >= 4) -1f else 0f
                    org.libsdl.app.SwordManPad.axis(axis, v)
                    main.postDelayed({ org.libsdl.app.SwordManPad.axis(axis, rest) }, ms.toLong())
                }
                // "memdump NOME": a secao de dados do XEX em logs/NOME.bin (achar o estado jogo/menus).
                cmd.startsWith("memdump ") -> NativeGameState.dumpFight(
                    java.io.File(com.dfdx047.zandatsu.data.AppPaths.logsDir, cmd.substringAfter(' ').trim() + ".bin").absolutePath, 0,
                )
                // "cvar nome=valor": muda uma cvar ao vivo sem gravar no mgr.toml (medicoes A/B pelo PC).
                cmd.startsWith("cvar ") -> cmd.substringAfter(' ').split('=', limit = 2).takeIf { it.size == 2 }?.let {
                    NativeGameState.setCvars(mapOf(it[0].trim() to it[1].trim()), persist = false)
                }
            }
        }
    }

    fun register() {
        ContextCompat.registerReceiver(activity, receiver, IntentFilter(ACTION), ContextCompat.RECEIVER_EXPORTED)
        current = this
    }

    fun unregister() {
        try {
            activity.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        if (current === this) current = null
        main.removeCallbacksAndMessages(null)
    }

    // --------------------------------------------------------------- gravar

    private var recording = false
    private var recT0 = 0L
    private var recLast = 0L
    private val recLines = ArrayList<String>()

    private fun startRecording() {
        recLines.clear()
        recording = false
        whenRunning {
            recT0 = SystemClock.uptimeMillis()
            recLast = recT0
            recording = true
            AppLog.i("autopilot", "a gravar os botoes (primeiros frames ja apresentados)")
        }
    }

    private fun stopRecording() {
        recording = false
        try {
            seqFile.writeText(recLines.joinToString("\n") + "\n")
            AppLog.i("autopilot", "gravado ${seqFile.name}: ${recLines.size / 2} botoes")
        } catch (e: Exception) {
            AppLog.w("autopilot", "nao gravou ${seqFile.name}", e)
        }
    }

    private fun onKey(event: KeyEvent) {
        if (!recording || event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return
        val input = fromKeyCode(event.keyCode) ?: return
        val now = SystemClock.uptimeMillis()
        recLines += "wait ${now - recLast}"
        recLines += "press ${input.name}"
        recLast = now
    }

    // --------------------------------------------------------------- repetir

    private fun runAuto(settleMs: Long, withCapture: Boolean = false, attack: Boolean = false) {
        val lines = try {
            seqFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        } catch (_: Exception) {
            emptyList()
        }
        if (lines.isEmpty()) AppLog.w("autopilot", "sem ${seqFile.name}: autoteste onde o jogo estiver", null)
        whenRunning {
            // Fotos do caminho: os logos do inicio (videos CRI) e o menu antes de entrar no jogo
            // (no Turnip, 21/10: logos invisiveis e menu azul/verde).
            val logs = File(AppPaths.appDir, "logs")
            main.postDelayed({ TurnipSweep.capture(activity, File(logs, "autopilot_1_logos.jpg")) {} }, 6000)
            main.postDelayed({ TurnipSweep.capture(activity, File(logs, "autopilot_2_logos.jpg")) {} }, 12000)
            // Esperas x1.5 (os carregamentos variam de arranque para arranque; um botao carregado
            // durante um carregamento perde-se - Cube, 21/10: ficou no menu do titulo) e, no fim,
            // mais 3 "A" de 3 em 3 s (no menu entram no jogo; no gameplay sao so ataques).
            var t = 0L
            for (line in lines) {
                val arg = line.substringAfter(' ', "")
                when {
                    line.startsWith("wait") -> t += (arg.toLongOrNull() ?: 0L) * 3 / 2
                    line.startsWith("press") -> parse(arg)?.let { input -> main.postDelayed({ press(input) }, t) }
                }
            }
            if (lines.isNotEmpty()) {
                val menuAt = (t - 2000).coerceAtLeast(14000)
                main.postDelayed({ TurnipSweep.capture(activity, File(logs, "autopilot_3_menu.jpg")) {} }, menuAt)
                repeat(3) {
                    t += 3000
                    main.postDelayed({ press(PadInput.A) }, t)
                }
            }
            main.postDelayed({
                AppLog.i("autopilot", "caminho repetido; autoteste em ${settleMs / 1000} s")
            }, t)
            // Com "attack" (22/10): golpes leves (X) e fortes (Y) durante a espera e o autoteste,
            // para a cena ter os efeitos dos golpes (o que pesa nas lutas) e nao o Raiden parado.
            if (attack) {
                var a = t + 2000
                val end = t + settleMs + 240_000
                while (a < end) {
                    main.postDelayed({ press(PadInput.X) }, a)
                    if ((a / 450) % 3 == 0L) main.postDelayed({ press(PadInput.Y) }, a + 200)
                    a += 450
                }
            }
            // Com captura: 2 frames gravados em .dfc a meio da espera, antes do autoteste.
            if (withCapture) main.postDelayed({
                AppLog.i("autopilot", "captura de frames")
                captureFrames()
            }, t + settleMs / 2)
            main.postDelayed({ selfTest() }, t + settleMs)
        }
    }

    /** Espera os primeiros frames do jogo (o mesmo ponto de partida da gravacao). */
    private fun whenRunning(action: () -> Unit) {
        main.post(object : Runnable {
            override fun run() {
                if (NativeGameState.frames() > 30) action() else main.postDelayed(this, 250)
            }
        })
    }

    companion object {
        const val ACTION = "com.dfdx047.zandatsu.CMD"
        const val SETTLE_MS = 30_000
        private var current: AutoPilot? = null

        /** GameActivity.dispatchKeyEvent: botoes do comando fisico (para a gravacao). */
        @JvmStatic
        fun onKeyEvent(event: KeyEvent) {
            current?.onKey(event)
        }

        fun parse(name: String): PadInput? = PadInput.entries.firstOrNull { it.name.equals(name.trim(), true) }

        /** "LT:30 LT+X:6" -> passos; null se algum passo nao se entende. */
        fun parseSequence(text: String): List<MacroStep>? {
            val steps = mutableListOf<MacroStep>()
            for (step in text.trim().split(Regex("\\s+"))) {
                val parts = step.split(':')
                val ticks = parts.getOrNull(1)?.toIntOrNull() ?: 6
                val buttons = parts.getOrNull(0).orEmpty()
                val inputs = mutableSetOf<PadInput>()
                if (buttons != "-") {
                    for (name in buttons.split('+')) inputs += parse(name) ?: return null
                }
                steps += MacroStep(inputs, ticks.coerceIn(1, 600))
            }
            return steps.ifEmpty { null }
        }

        fun fromKeyCode(code: Int): PadInput? = when (code) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER -> PadInput.A
            KeyEvent.KEYCODE_BUTTON_B -> PadInput.B
            KeyEvent.KEYCODE_BUTTON_X -> PadInput.X
            KeyEvent.KEYCODE_BUTTON_Y -> PadInput.Y
            KeyEvent.KEYCODE_BUTTON_L1 -> PadInput.LB
            KeyEvent.KEYCODE_BUTTON_R1 -> PadInput.RB
            KeyEvent.KEYCODE_BUTTON_START -> PadInput.START
            KeyEvent.KEYCODE_BUTTON_SELECT -> PadInput.BACK
            KeyEvent.KEYCODE_BUTTON_THUMBL -> PadInput.L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> PadInput.R3
            KeyEvent.KEYCODE_DPAD_UP -> PadInput.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> PadInput.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> PadInput.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> PadInput.RIGHT
            else -> null
        }
    }
}
