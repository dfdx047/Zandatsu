// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.pc

import android.app.NativeActivity
import android.os.Bundle
import android.os.SystemClock
import android.system.Os
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import com.dfdx047.zandatsu.drivers.DriverRepository
import com.dfdx047.zandatsu.game.GameOverlay
import org.libsdl.app.SwordManPad
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Jogo de PC (MGR:R) num processo proprio (:pcgame), usando NativeActivity + libmgrlab.so + DXVK 2.7.1 Native.
 * v1.5:
 * - Passa MGR_LANGUAGE (pt/es/en), MGR_WINDOW_MODE, MGR_VSYNC, MGR_ASPECT e MGR_RENDER_SIZE.
 * - Suporta controles compactos de menu (compartilhados com a versao 360) + toque direto nos menus.
 * - Sincroniza conquistas desbloqueadas na sessao com o banner + som do Zandatsu.
 */
class PcGameActivity : NativeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        try {
            val exe = File(PcGame.exePath(this).ifEmpty { PcGame.findExe().orEmpty().also { PcGame.setExePath(this, it) } })
            if (!exe.isFile) throw PcGame.PcException("executavel nao encontrado: ${exe.path}")
            val t0 = System.nanoTime()
            val fd = PcGame.decryptToMemfd(this, exe)
            Log.i(TAG, "libmgrpc desencriptado em ${(System.nanoTime() - t0) / 1_000_000} ms (fd $fd)")
            Os.setenv("MGR_LIB_FD", fd.toString(), true)
            Os.setenv("MGR_EXE", exe.absolutePath, true)
            Os.setenv("MGR_HOOK_DIR", applicationInfo.nativeLibraryDir + "/", true)
            if (PcGame.profile(this).isEmpty()) PcGame.applyProfile(this, exe.absolutePath, PcGame.defaultProfile())
            Os.setenv("MGR_RENDER_SIZE", PcGame.renderSize(this), true)
            Os.setenv("MGR_FPS_CAP", PcGame.fpsCap(this).toString(), true)
            Os.setenv("MGR_WINDOW_MODE", PcGame.windowMode(this).toString(), true)
            Os.setenv("MGR_VSYNC", if (PcGame.vsync(this)) "1" else "0", true)
            Os.setenv("MGR_ASPECT", PcGame.aspectMode(this).toString(), true)
            Os.setenv("MGR_SIGNAL_SPIN_US", "0", true)
            // Inclui todas as threads guest na sessao ADPF (Android 12+): essencial em SoCs MediaTek/Dimensity
            // onde uclamp_min e bloqueado e o scheduler derruba os nucleos BIG para ~1.8 GHz durante gameplay.
            Os.setenv("MGR_ADPF_ALL", "1", true)
            val isAdreno = DriverRepository.isAdreno()
            if (!isAdreno) {
                // GPUs Mali/PowerVR: FP16 forcado em fragment shaders, remocao de barreiras de vertex
                // e cache de descriptor sets causam corrupcao grafica e VK_ERROR_DEVICE_LOST no tiler Mali.
                Os.setenv("MGR_GPU_MALI", "1", true)
                Os.setenv("MGR_DXVK_FP16", "0", true)
                Os.setenv("MGR_DXVK_FRAG_BARRIER", "0", true)
                Os.setenv("MGR_DXVK_DESC_CACHE", "0", true)
            } else {
                Os.setenv("MGR_GPU_MALI", "0", true)
            }
            val appLang = try {
                resources.configuration.locales[0].language.lowercase(Locale.ROOT)
            } catch (_: Exception) {
                Locale.getDefault().language.lowercase(Locale.ROOT)
            }
            Os.setenv("MGR_LANGUAGE", appLang, true)

            val hz = if (PcGame.frameInterp(this)) preferSixtyHz() else display?.refreshRate?.roundToInt() ?: 60
            PcGame.dxvkPresentEnv(this, hz).forEach { (k, v) -> Os.setenv(k, v, true) }
            Log.i(TAG, "present: fsr=${PcGame.fsrMode(this)} out=${PcGame.fsrOut(this)} fi=${PcGame.frameInterp(this)} fiq=${PcGame.fiQuality(this)} vsync=${PcGame.vsync(this)} lang=$appLang tela=$hz Hz")
            Os.setenv("MGR_MT", if (PcGame.multithread(this)) "1" else "0", true)
            val drv = PcGame.driverDir(this)
            val installed = DriverRepository.installed().firstOrNull { it.dir.absolutePath == drv }
            activeDriverLabel = installed?.name ?: "Sistema"
            if (installed != null) {
                val dir = File(filesDir, "pcdriver").apply { mkdirs() }
                val lib = File(dir, installed.library.name)
                if (lib.length() != installed.library.length()) installed.library.copyTo(lib, overwrite = true)
                Os.setenv("MGR_DRIVER_DIR", dir.absolutePath + "/", true)
                Os.setenv("MGR_DRIVER_NAME", lib.name, true)
                Log.i(TAG, "driver ${installed.name} (${installed.library})")
            } else {
                Log.i(TAG, "driver do sistema")
            }
        } catch (e: Exception) {
            Log.e(TAG, "nao arrancou", e)
            Os.setenv("MGR_START_ERROR", e.message ?: e.toString(), true)
        }
        SwordManPad.setSink(pad)
        super.onCreate(savedInstanceState)
        window.takeInputQueue(null)
        immersive()
        overlay = GameOverlay(this, pcMode = true, host = layer).also {
            it.onMenuChanged = { open -> toNative { nativePause(open) } }
            it.onPcPulse = { names, ms -> toNative { nativePulseButtons(names, ms) } }
            it.onPcPerfStats = { out -> try { nativePerfStats(out) } catch (_: UnsatisfiedLinkError) { false } }
            it.onPcUiMode = { try { nativeUiMode() } catch (_: UnsatisfiedLinkError) { 0 } }
            it.onPcPollAchievements = { try { nativePollAchievements() } catch (_: UnsatisfiedLinkError) { "" } }
            it.pcDriverLabel = activeDriverLabel
            it.onCreate()
        }
        window.decorView.post { showLayer() }
    }

    private var activeDriverLabel: String = "Sistema"

    private val layer: android.widget.FrameLayout by lazy {
        object : android.widget.FrameLayout(this) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                overlayTouch(ev)
                return super.dispatchTouchEvent(ev)
            }
        }
    }

    private fun showLayer() {
        val token = window.decorView.windowToken
        if (token == null) {
            window.decorView.postDelayed({ showLayer() }, 100)
            return
        }
        if (layer.parent != null) return
        val lp = android.view.WindowManager.LayoutParams(
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            this.token = token
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        try {
            windowManager.addView(layer, lp)
        } catch (e: Exception) {
            Log.e(TAG, "camada dos controles", e)
        }
    }

    private var overlay: GameOverlay? = null

    private val pad = object : SwordManPad.Sink {
        private var buttons = 0
        private var hat = 0
        private val axes = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f)
        override fun button(keycode: Int, down: Boolean) {
            synchronized(this) {
                val bit = BUTTON_BITS[keycode]
                if (bit != null) buttons = if (down) buttons or (1 shl bit) else buttons and (1 shl bit).inv()
                val h = HAT_BITS[keycode]
                if (h != null) hat = if (down) hat or h else hat and h.inv()
                send()
            }
        }
        override fun axis(axis: Int, value: Float) {
            synchronized(this) {
                if (axis !in 0..5) return
                axes[axis] = if (axis >= 4) (value + 1f) / 2f else value
                send()
            }
        }
        private fun send() = try { nativeTouchPad(buttons, hat, axes) } catch (_: UnsatisfiedLinkError) {}
    }

    private external fun nativeKey(event: KeyEvent)
    private external fun nativeMotion(event: MotionEvent)
    private external fun nativeTouchPad(buttons: Int, hat: Int, axes: FloatArray)
    private external fun nativePointer(x: Float, y: Float, phase: Int)
    private external fun nativePause(paused: Boolean)
    private external fun nativePulseButtons(names: String, ms: Int)
    private external fun nativePerfStats(out: FloatArray): Boolean
    private external fun nativeUiMode(): Int
    private external fun nativePollAchievements(): String

    private fun toNative(block: () -> Unit): Boolean = try { block(); true } catch (_: UnsatisfiedLinkError) { false }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        overlay?.let { o ->
            o.onPhysicalInput(event)
            if (o.onMenuKeyEvent(event)) return true
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                    if (o.isMenuOpen()) o.onBackPressed() else o.openMenu()
                }
                return true
            }
        }
        if (toNative { nativeKey(event) }) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        overlay?.let { o ->
            o.onPhysicalInput(event)
            if (o.onMenuMotion(event)) return true
        }
        if (toNative { nativeMotion(event) }) return true
        return super.dispatchGenericMotionEvent(event)
    }

    private var tapX = 0f
    private var tapY = 0f
    private var tapAt = 0L
    private var tapping = false
    private var tapMaxFingers = 0

    private fun overlayTouch(event: MotionEvent) {
        val o = overlay ?: return
        if (o.isMenuOpen()) return
        val inMenu = o.isPcMenuMode()
        val inCutscene = o.isPcCutsceneMode()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tapping = !inCutscene && !o.touchOwnsPoint(event.x, event.y)
                tapX = event.x
                tapY = event.y
                tapAt = SystemClock.uptimeMillis()
                tapMaxFingers = 1
                if (tapping && inMenu) {
                    val w = window.decorView.width.toFloat().coerceAtLeast(1f)
                    val h = window.decorView.height.toFloat().coerceAtLeast(1f)
                    toNative { nativePointer(tapX / w, tapY / h, 1) }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (tapping) tapMaxFingers = maxOf(tapMaxFingers, event.pointerCount)
            }
            MotionEvent.ACTION_CANCEL -> tapping = false
            MotionEvent.ACTION_UP -> if (tapping) {
                tapping = false
                val dx = event.x - tapX
                val dy = event.y - tapY
                val dist = Math.hypot(dx.toDouble(), dy.toDouble())
                val dt = SystemClock.uptimeMillis() - tapAt
                val swipeMin = 34f * resources.displayMetrics.density
                val tapMax = 24f * resources.displayMetrics.density
                when {
                    inMenu && dist >= swipeMin && dt < 650 && tapMaxFingers == 1 -> {
                        val dir = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            if (dx > 0) "RIGHT" else "LEFT"
                        } else {
                            if (dy > 0) "DOWN" else "UP"
                        }
                        toNative { nativePulseButtons(dir, 100) }
                    }
                    dist < tapMax && dt < 420 -> {
                        if (inMenu && tapMaxFingers >= 2) {
                            toNative { nativePulseButtons("B", 120) }
                        } else if (inMenu || o.currentLayoutKind() == com.dfdx047.zandatsu.controls.LayoutKind.MENU) {
                            val w = window.decorView.width.toFloat().coerceAtLeast(1f)
                            val h = window.decorView.height.toFloat().coerceAtLeast(1f)
                            toNative {
                                nativePointer(tapX / w, tapY / h, 0)
                                nativePointer(tapX / w, tapY / h, 2)
                                nativePulseButtons("A", 120)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() { super.onResume(); overlay?.onResume() }
    override fun onPause() { overlay?.onPause(); super.onPause() }
    override fun onDestroy() {
        if (layer.parent != null) runCatching { windowManager.removeViewImmediate(layer) }
        overlay?.onDestroy()
        overlay = null
        SwordManPad.setSink(null)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    private fun preferSixtyHz(): Int {
        val d = display ?: return 60
        val cur = d.mode
        val sixty = d.supportedModes
            .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            .minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }
        if (sixty != null && kotlin.math.abs(sixty.refreshRate - 60f) < 1f) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = sixty.modeId }
            return 60
        }
        return cur.refreshRate.roundToInt()
    }

    private fun immersive() {
        window.decorView.windowInsetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    companion object {
        private const val TAG = "MGRPC"
        private val BUTTON_BITS = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to 0, KeyEvent.KEYCODE_BUTTON_B to 1, KeyEvent.KEYCODE_BUTTON_X to 2,
            KeyEvent.KEYCODE_BUTTON_Y to 3, KeyEvent.KEYCODE_BUTTON_L1 to 4, KeyEvent.KEYCODE_BUTTON_R1 to 5,
            KeyEvent.KEYCODE_BUTTON_SELECT to 6, KeyEvent.KEYCODE_BUTTON_START to 7,
            KeyEvent.KEYCODE_BUTTON_THUMBL to 8, KeyEvent.KEYCODE_BUTTON_THUMBR to 9,
        )
        private val HAT_BITS = mapOf(
            KeyEvent.KEYCODE_DPAD_UP to 1, KeyEvent.KEYCODE_DPAD_DOWN to 2,
            KeyEvent.KEYCODE_DPAD_LEFT to 4, KeyEvent.KEYCODE_DPAD_RIGHT to 8,
        )
    }
}
