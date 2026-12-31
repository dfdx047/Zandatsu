// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.dfdx047.zandatsu.ui.LauncherApp
import com.dfdx047.zandatsu.ui.LauncherViewModel
import com.dfdx047.zandatsu.ui.theme.SwordManTheme

/**
 * Launcher Zandatsu (Jetpack Compose). AppCompatActivity por causa do idioma
 * por app (pt/en/es) tambem em Android 11 e 12.
 * Issue #169: suporta abrir direto no jogo quando autoLaunchGame esta ativo (ignorado ao voltar do jogo).
 */
class LauncherActivity : AppCompatActivity() {
    private val vm: LauncherViewModel by viewModels()
    private var autoLaunchedThisSession = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val fromGame = intent?.getBooleanExtra("from_game", false) == true
        if (!fromGame && !autoLaunchedThisSession && vm.autoLaunchGame && vm.install?.playable == true && !vm.needsProfile) {
            autoLaunchedThisSession = true
            vm.play(this)
        }
        setContent {
            SwordManTheme(themeMode = vm.themeMode, darkMode = vm.darkMode) {
                LauncherApp(vm)
            }
        }
        vm.checkUpdatesOnLaunch()
    }

    override fun onResume() {
        super.onResume()
        if (vm.continueTurnipSweep(this)) return
        vm.reloadAfterGame()
    }
}
