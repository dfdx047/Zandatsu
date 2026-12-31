// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.game

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import java.io.File
import java.util.Locale

/**
 * HUD de desempenho ao vivo para o port de PC (ligar/desligar na launcher e no menu de pausa):
 *  - nivel 0: desligado
 *  - nivel 1: simples (FPS real, FPS FI se ativo, frame time ms)
 *  - nivel 2: completo (FPS, FI, ms, resolucao, CPU % + clocks BIG/LITTLE MHz, GPU %/MHz, temp C, RAM MB, driver)
 *
 * Atualizado a cada 500 ms sem alocacoes pesadas ou Compose por quadro.
 */
class PerfHudView(
    context: Context,
    private val driverLabel: String,
    private val readNativeStats: (FloatArray) -> Boolean,
) : TextView(context) {

    var level: Int = 2
        set(value) {
            field = value.coerceIn(0, 2)
            visibility = if (field == 0) View.GONE else View.VISIBLE
            if (field > 0) start() else stop()
        }

    private val handler = Handler(Looper.getMainLooper())
    private val stats = FloatArray(8)
    private var running = false
    private var prevProcTicks = -1L
    private var prevSampleNs = 0L

    private val gpuClkFile = firstReadable("/sys/class/kgsl/kgsl-3d0/gpuclk", "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq")
    private val gpuBusyFile = firstReadable("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")
    private val gpuTempFile = firstReadable("/sys/class/kgsl/kgsl-3d0/temp")
    private val cpuLittleClk = firstReadable("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq")
    private val cpuBigClk = firstReadable(
        "/sys/devices/system/cpu/cpu4/cpufreq/scaling_cur_freq",
        "/sys/devices/system/cpu/cpu6/cpufreq/scaling_cur_freq",
        "/sys/devices/system/cpu/cpu7/cpufreq/scaling_cur_freq",
    )

    private val tick = object : Runnable {
        override fun run() {
            if (!running || level == 0) return
            updateText()
            handler.postDelayed(this, 500L)
        }
    }

    init {
        val d = resources.displayMetrics.density
        typeface = Typeface.MONOSPACE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        setTextColor(Color.parseColor("#F2F5F8"))
        setShadowLayer(2f, 1f, 1f, Color.BLACK)
        setPadding((8 * d).toInt(), (5 * d).toInt(), (8 * d).toInt(), (5 * d).toInt())
        background = GradientDrawable().apply {
            cornerRadius = 8f * d
            setColor(Color.argb(175, 14, 18, 24))
            setStroke((1f * d).toInt(), Color.argb(145, 255, 210, 122))
        }
        isClickable = false
        isFocusable = false
        text = "FPS --"
    }

    fun start() {
        if (running || level == 0) return
        running = true
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
    }

    private fun updateText() {
        val ok = runCatching { readNativeStats(stats) }.getOrDefault(false)
        val realFps = if (ok) stats[0] else 0f
        val frameMs = if (ok) stats[1] else 0f
        val dispFps = if (ok) stats[2] else 0f
        val fiOn = ok && stats[3] > 0.5f
        val rw = if (ok) stats[4].toInt() else 0
        val rh = if (ok) stats[5].toInt() else 0

        val fpsColor = when {
            (if (fiOn) dispFps else realFps) >= 50f -> Color.parseColor("#6EE7B7")
            (if (fiOn) dispFps else realFps) >= 28f -> Color.parseColor("#FDE68A")
            else -> Color.parseColor("#FCA5A5")
        }
        setTextColor(if (level == 1) fpsColor else Color.parseColor("#F2F5F8"))

        if (level == 1) {
            text = if (fiOn) {
                String.format(Locale.ROOT, "FPS %.1f → %.1f FI  |  %.1f ms", realFps, dispFps, frameMs)
            } else {
                String.format(Locale.ROOT, "FPS %.1f  |  %.1f ms", realFps, frameMs)
            }
            return
        }

        val cpuPct = sampleProcessCpuPct()
        val bigMhz = readKhzAsMhz(cpuBigClk)
        val litMhz = readKhzAsMhz(cpuLittleClk)
        val gpuMhz = readHzAsMhz(gpuClkFile)
        val sysGpuBusy = readIntPrefix(gpuBusyFile)
        val kgslBusy = if (ok && stats.size >= 8 && stats[7] >= 0f) stats[7].toInt().coerceIn(0, 100) else -1
        val gpuBusy = if (sysGpuBusy >= 0) sysGpuBusy else kgslBusy
        val tempC = readTempC()
        val ramMb = readRamMb()

        val sb = StringBuilder(192)
        if (fiOn) {
            sb.append(String.format(Locale.ROOT, "FPS %.1f → %.1f FI  (%.1f ms)\n", realFps, dispFps, frameMs))
        } else {
            sb.append(String.format(Locale.ROOT, "FPS %.1f  (%.1f ms)\n", realFps, frameMs))
        }
        if (rw > 0 && rh > 0) {
            sb.append(String.format(Locale.ROOT, "RES %dx%d · %s\n", rw, rh, driverLabel))
        } else {
            sb.append("DRV ").append(driverLabel).append('\n')
        }
        sb.append(String.format(Locale.ROOT, "CPU %3.0f%%", cpuPct))
        if (bigMhz > 0 || litMhz > 0) {
            sb.append(String.format(Locale.ROOT, " · B:%d L:%d MHz", bigMhz, litMhz))
        }
        sb.append('\n')
        if (gpuBusy >= 0 || gpuMhz > 0) {
            sb.append("GPU ")
            if (gpuBusy >= 0) sb.append(gpuBusy).append('%')
            if (gpuMhz > 0) sb.append(if (gpuBusy >= 0) " · " else "").append(gpuMhz).append(" MHz")
            sb.append('\n')
        }
        sb.append(String.format(Locale.ROOT, "RAM %d MB", ramMb))
        if (tempC > 0f) {
            sb.append(String.format(Locale.ROOT, " · %.1f°C", tempC))
        }
        text = sb.toString()
    }

    private fun sampleProcessCpuPct(): Float {
        return try {
            val s = File("/proc/self/stat").readText()
            val close = s.lastIndexOf(')')
            val f = s.substring(close + 2).split(' ')
            val ticks = f[11].toLong() + f[12].toLong()
            val now = System.nanoTime()
            val prevT = prevProcTicks
            val prevNs = prevSampleNs
            prevProcTicks = ticks
            prevSampleNs = now
            if (prevT < 0 || now <= prevNs) return 0f
            val secs = (now - prevNs) / 1e9
            val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
            (((ticks - prevT) / 100.0 / secs) / cores * 100.0).toFloat().coerceIn(0f, 100f)
        } catch (_: Exception) {
            0f
        }
    }

    private fun readRamMb(): Int {
        // /proc/self/statm evita o parser de /proc/self/smaps (Debug.getMemoryInfo gastava ~3,5% de CPU no simpleperf!)
        try {
            val parts = File("/proc/self/statm").readText().trim().split(' ')
            if (parts.size >= 2) {
                val rssPages = parts[1].toLongOrNull() ?: 0L
                if (rssPages > 0L) return ((rssPages * 4096L) / (1024L * 1024L)).toInt()
            }
        } catch (_: Exception) {
        }
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val out = ActivityManager.MemoryInfo()
            am.getMemoryInfo(out)
            ((out.totalMem - out.availMem) / (1024 * 1024)).toInt()
        } catch (_: Exception) {
            0
        }
    }

    private fun readTempC(): Float {
        readIntPrefix(gpuTempFile).takeIf { it > 0 }?.let { raw ->
            return if (raw > 1000) raw / 1000f else raw.toFloat()
        }
        return try {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            tenths / 10f
        } catch (_: Exception) {
            0f
        }
    }

    private fun readKhzAsMhz(f: File?): Int = readIntPrefix(f).let { if (it > 0) it / 1000 else 0 }
    private fun readHzAsMhz(f: File?): Int = try {
        val raw = f?.readText()?.trim()?.toLongOrNull() ?: 0L
        if (raw > 1_000_000L) (raw / 1_000_000L).toInt() else if (raw > 1000L) (raw / 1000L).toInt() else raw.toInt()
    } catch (_: Exception) {
        0
    }

    private fun readIntPrefix(f: File?): Int = try {
        f?.readText()?.trim()?.takeWhile { it.isDigit() }?.toIntOrNull() ?: -1
    } catch (_: Exception) {
        -1
    }

    private companion object {
        fun firstReadable(vararg paths: String): File? =
            paths.map(::File).firstOrNull { it.canRead() && runCatching { it.readText() }.isSuccess }
    }
}
