// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.data

import android.content.Context
import android.view.WindowManager

/**
 * A tela deste aparelho, lida ao abrir a app (launcher e processo do jogo): a proporcao "auto" e a opcao "usar a
 * resolucao da tela" (02/11) partem daqui. As barras em si ja saem da janela real (FitFrame, backend/present.cpp).
 */
object ScreenInfo {
    /** Em pixels, deitada; 0 antes do init. */
    var long = 0
        private set
    var short = 0
        private set

    fun init(context: Context) {
        val m = context.resources.displayMetrics
        val bounds = runCatching {
            context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
        }.getOrNull()
        val w = bounds?.width() ?: m.widthPixels
        val h = bounds?.height() ?: m.heightPixels
        long = maxOf(w, h)
        short = minOf(w, h)
    }

    /** A mesma margem do DisplayRates.isWiderThan16x9. */
    val widerThan16x9: Boolean
        get() = short > 0 && long.toFloat() / short > 16f / 9f + 0.02f

    /**
     * A proporcao da tela como se costuma escrever (x:9, meio ponto): 2712x1220 -> "20:9", 2400x1080 -> "20:9",
     * 2340x1080 -> "19.5:9", 1920x1080 -> "16:9". Para o nome do modo Ultrawide (12/11: "Widescreen" era o 16:9).
     */
    fun ratioLabel(): String = ratioLabel(long, short)

    fun ratioLabel(long: Int, short: Int): String {
        if (short <= 0) return "21:9"
        val x = Math.round(long.toFloat() / short * 9f * 2f) / 2f
        return (if (x % 1f == 0f) x.toInt().toString() else x.toString()) + ":9"
    }

    /**
     * O Renut so tem alturas fixas (render_scale.h): a menor que cobre a tela. Ex.: 1080 numa tela de 1080, 1440 numa
     * de 1220 (nao ha 1220). Sem tela lida: 720p.
     */
    fun matchedResolution(): InternalResolution {
        if (short <= 0) return InternalResolution.P720
        return HEIGHTS.firstOrNull { it.first >= short }?.second ?: InternalResolution.P2160
    }

    private val HEIGHTS = listOf(
        360 to InternalResolution.P360,
        540 to InternalResolution.P540,
        720 to InternalResolution.P720,
        1080 to InternalResolution.P1080,
        1440 to InternalResolution.P1440,
        2160 to InternalResolution.P2160,
    )
}
