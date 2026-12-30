// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.game

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.dfdx047.zandatsu.R
import java.io.File

/**
 * Banner/toast animado in-game para desbloqueio de conquistas (v1.5).
 * Fica no topo da tela, sem roubar foco do controle nem travar o frametime, com fila interna
 * para multiplos desbloqueios em sequencia.
 */
class AchievementToastView(context: Context) : FrameLayout(context) {

    data class ToastData(
        val title: String,
        val subtitle: String = "",
        val gamerscore: Int = 0,
        val progressText: String = "",
        val iconFile: File? = null,
    )

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<ToastData>()
    private var showing = false

    private val card: LinearLayout
    private val iconView: ImageView
    private val kickerView: TextView
    private val titleView: TextView
    private val metaView: TextView
    private val scoreBadge: TextView

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density).toInt()

    init {
        isClickable = false
        isFocusable = false
        clipChildren = false
        clipToPadding = false
        visibility = View.GONE

        card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(9f), dp(14f), dp(9f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14f).toFloat()
                setColor(Color.parseColor("#EA121620"))
                setStroke(dp(1.5f), Color.parseColor("#E6C24B"))
            }
            elevation = dp(8f).toFloat()
        }

        iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#33E6C24B"))
                setStroke(dp(1f), Color.parseColor("#99E6C24B"))
            }
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }
        card.addView(iconView, LinearLayout.LayoutParams(dp(42f), dp(42f)).apply {
            marginEnd = dp(10f)
        })

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        kickerView = TextView(context).apply {
            text = context.getString(R.string.achievement_unlocked_banner)
            setTextColor(Color.parseColor("#E6C24B"))
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        }
        titleView = TextView(context).apply {
            setTextColor(Color.parseColor("#F5F7FA"))
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        metaView = TextView(context).apply {
            setTextColor(Color.parseColor("#AAB3C2"))
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(kickerView)
        textCol.addView(titleView)
        textCol.addView(metaView)

        card.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(10f)
        })

        scoreBadge = TextView(context).apply {
            setTextColor(Color.parseColor("#121620"))
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(8f).toFloat()
                setColor(Color.parseColor("#E6C24B"))
            }
        }
        card.addView(scoreBadge, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        addView(
            card,
            LayoutParams(dp(340f), LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = dp(14f)
            },
        )
    }

    fun enqueue(item: ToastData, playSound: Boolean, soundVolume: Float = 1.0f) {
        main.post {
            queue.addLast(item)
            if (!showing) {
                showNext(playSound, soundVolume)
            } else if (playSound) {
                // O som toca quando cada item da fila entrar na tela (guardado no fluxo)
            }
        }
    }

    private var pendingSound = true
    private var pendingVolume = 1.0f

    fun enqueue(item: ToastData, notifyVisual: Boolean, playSound: Boolean, soundVolume: Float = 1.0f) {
        main.post {
            if (!notifyVisual) {
                if (playSound) AchievementChime.play(soundVolume)
                return@post
            }
            pendingSound = playSound
            pendingVolume = soundVolume
            queue.addLast(item)
            if (!showing) {
                showNext(playSound, soundVolume)
            }
        }
    }

    private fun showNext(playSound: Boolean, soundVolume: Float) {
        val next = queue.removeFirstOrNull()
        if (next == null) {
            showing = false
            visibility = View.GONE
            return
        }
        showing = true
        kickerView.text = context.getString(R.string.achievement_unlocked_banner)
        titleView.text = next.title
        val metaParts = listOfNotNull(
            next.subtitle.takeIf { it.isNotBlank() },
            next.progressText.takeIf { it.isNotBlank() },
        )
        metaView.text = metaParts.joinToString(" · ")
        metaView.visibility = if (metaParts.isEmpty()) View.GONE else View.VISIBLE

        if (next.gamerscore > 0) {
            scoreBadge.text = "${next.gamerscore}G"
            scoreBadge.visibility = View.VISIBLE
        } else {
            scoreBadge.visibility = View.GONE
        }

        val bmp = next.iconFile?.takeIf { it.isFile }?.let {
            runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull()
        }
        if (bmp != null) {
            iconView.setPadding(0, 0, 0, 0)
            iconView.colorFilter = null
            iconView.setImageBitmap(bmp)
        } else {
            iconView.setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
            iconView.setImageResource(R.drawable.ic_btn_action)
            iconView.setColorFilter(Color.parseColor("#E6C24B"))
        }

        visibility = View.VISIBLE
        card.animate().cancel()
        card.alpha = 0f
        card.translationY = -dp(56f).toFloat()
        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(300L)
            .setInterpolator(DecelerateInterpolator())
            .start()

        if (playSound) {
            AchievementChime.play(soundVolume)
        }

        main.postDelayed({
            card.animate()
                .alpha(0f)
                .translationY(-dp(36f).toFloat())
                .setDuration(280L)
                .withEndAction {
                    showNext(pendingSound, pendingVolume)
                }
                .start()
        }, 3800L)
    }

    fun clear() {
        main.removeCallbacksAndMessages(null)
        queue.clear()
        showing = false
        card.animate().cancel()
        visibility = View.GONE
    }
}
