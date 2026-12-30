// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

@file:OptIn(ExperimentalMaterial3Api::class)

package com.dfdx047.zandatsu.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.IconButton
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.font.FontFamily
import com.dfdx047.zandatsu.SwordManApp
import com.dfdx047.zandatsu.data.CrashReport
import com.dfdx047.zandatsu.data.ErrorKind
import com.dfdx047.zandatsu.data.LogExporter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dfdx047.zandatsu.R
import com.dfdx047.zandatsu.ui.screens.AboutScreen
import com.dfdx047.zandatsu.ui.screens.AchievementsScreen
import com.dfdx047.zandatsu.ui.screens.ControlsScreen
import com.dfdx047.zandatsu.ui.screens.DebugScreen
import com.dfdx047.zandatsu.ui.screens.DriversScreen
import com.dfdx047.zandatsu.ui.screens.HomeScreen
import com.dfdx047.zandatsu.ui.screens.PerformanceScreen
import com.dfdx047.zandatsu.ui.screens.SettingsScreen
import com.dfdx047.zandatsu.ui.theme.DfColors

/**
 * 12/11: cinco destinos na barra (Inicio, Graficos, Controles, Drivers, Mais) em vez de oito icones sem nome; Sistema,
 * Depuracao e Sobre ficam dentro de "Mais" ([main] = false) e o "Pular as logos" (a antiga aba Cheats) foi para o Inicio.
 */
enum class LauncherTab(@StringRes val title: Int, val icon: ImageVector, val main: Boolean = true) {
    HOME(R.string.tab_home, Icons.Filled.Home),
    PC(R.string.tab_pc, Icons.Filled.Computer),
    PERFORMANCE(R.string.tab_graphics, Icons.Filled.Tune),
    CONTROLS(R.string.tab_controls, Icons.Filled.Gamepad),
    DRIVERS(R.string.tab_drivers, Icons.Filled.Memory),
    MORE(R.string.tab_more, Icons.Filled.MoreHoriz),
    ACHIEVEMENTS(R.string.tab_achievements, Icons.Filled.EmojiEvents, main = false),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings, main = false),
    DEBUG(R.string.tab_debug, Icons.Filled.BugReport, main = false),
    ABOUT(R.string.tab_about, Icons.Filled.Info, main = false),
}

/**
 * O launcher. Retrato: o conteudo e a barra de navegacao em baixo, com o nome de cada destino. Paisagem (12/11, telas
 * 20:9 deitadas tinham so ~400 dp de altura e a barra comia 80): um trilho a esquerda e o conteudo centrado.
 */
@Composable
fun LauncherApp(vm: LauncherViewModel) {
    var tab by rememberSaveable { mutableStateOfTab() }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(vm.message) {
        val m = vm.message ?: return@LaunchedEffect
        snackbar.showSnackbar(context.getString(m.res, *m.args.toTypedArray()))
        vm.message = null
    }
    // Voltar: de Sistema/Depuracao/Sobre para "Mais"; de outro destino para o Inicio; no Inicio sai.
    BackHandler(enabled = tab != LauncherTab.HOME) {
        tab = if (!tab.main) LauncherTab.MORE else LauncherTab.HOME
    }

    // Primeiro arranque: o jogador escolhe o perfil do 360 so quando estiver fora da aba PC.
    if (vm.needsProfile && tab != LauncherTab.PC) com.dfdx047.zandatsu.ui.screens.ProfilePicker(vm)

    val config = LocalConfiguration.current
    val rail = config.screenWidthDp > config.screenHeightDp && config.screenWidthDp >= 600
    val current = if (tab.main) tab else LauncherTab.MORE
    val pcAvailable = remember { com.dfdx047.zandatsu.pc.PcGame.available(context) }
    val mains = LauncherTab.entries.filter { it.main && (it != LauncherTab.PC || pcAvailable) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!rail) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 0.dp,
                ) {
                    mains.forEach { t ->
                        NavigationBarItem(
                            selected = t == current,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, null) },
                            label = { Text(stringResource(t.title), maxLines = 1, softWrap = false) },
                            alwaysShowLabel = true,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { inner ->
        Row(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .background(MaterialTheme.colorScheme.background),
        ) {
            if (rail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    windowInsets = WindowInsets(0),
                ) {
                    Spacer(Modifier.weight(1f))
                    mains.forEach { t ->
                        NavigationRailItem(
                            selected = t == current,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, null) },
                            label = { Text(stringResource(t.title), maxLines = 1, softWrap = false) },
                            alwaysShowLabel = true,
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                BusyBar(vm.busy)
                if (!tab.main) SubScreenHeader(tab) { tab = LauncherTab.MORE }
                TabContent(tab, vm) { tab = it }
            }
        }
    }

    if (vm.showGpuNotice && tab != LauncherTab.PC) GpuNotice(vm, openTab = { tab = it })
    if (vm.showWhatsNew && !vm.showGpuNotice && !vm.needsProfile && tab != LauncherTab.PC) WhatsNewDialog(vm)
    if (vm.showUpdateDialog) UpdateDialog(vm)
    vm.errorReport?.let { ErrorDialog(vm, it, openTab = { t -> tab = t }) }
}

/** Titulo de Sistema / Depuracao / Sobre, com a seta para voltar a "Mais". */
@Composable
private fun SubScreenHeader(tab: LauncherTab, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
        }
        Icon(tab.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(tab.title), style = MaterialTheme.typography.titleLarge)
    }
}

private fun mutableStateOfTab() = androidx.compose.runtime.mutableStateOf(LauncherTab.HOME)

@Composable
private fun BusyBar(busy: Busy?) {
    if (busy == null) return
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            stringResource(busy.label) + if (busy.detail.isNotEmpty()) " · ${busy.detail}" else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.heightIn(min = 4.dp))
        if (busy.progress != null) {
            LinearProgressIndicator(progress = { busy.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TabContent(tab: LauncherTab, vm: LauncherViewModel, goTo: (LauncherTab) -> Unit) {
    // Paisagem larga: o conteudo fica numa coluna de ate 920 dp, centrada (cartoes de 900 dp de largura liam-se mal).
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.fillMaxHeight().widthIn(max = 920.dp)) {
            when (tab) {
                LauncherTab.HOME -> HomeScreen(vm, goTo)
                LauncherTab.PC -> com.dfdx047.zandatsu.ui.screens.PcScreen(goTo)
                LauncherTab.PERFORMANCE -> PerformanceScreen(vm)
                LauncherTab.CONTROLS -> ControlsScreen(vm)
                LauncherTab.DRIVERS -> DriversScreen(vm)
                LauncherTab.MORE -> com.dfdx047.zandatsu.ui.screens.MoreScreen(goTo)
                LauncherTab.ACHIEVEMENTS -> AchievementsScreen(vm)
                LauncherTab.DEBUG -> DebugScreen(vm)
                LauncherTab.SETTINGS -> SettingsScreen(vm)
                LauncherTab.ABOUT -> AboutScreen(vm)
            }
        }
    }
}

/**
 * Aviso de primeiro arranque (e pelo Sobre). 27/10: o texto do driver depende do que o driver ativo roda
 * (RenutSupport.blocker), nao de ser Adreno: Adreno 650 com o driver do sistema -> precisa do Turnip MrPurple T19;
 * Adreno 730+ -> sistema e Turnip, sem aviso. Depois o perfil sugerido (GpuSuggestion) pelo nome real. Fechar marca-o
 * como visto.
 */
@Composable
private fun GpuNotice(vm: LauncherViewModel, openTab: (LauncherTab) -> Unit) {
    AlertDialog(
        onDismissRequest = { vm.dismissGpuNotice() },
        icon = { Icon(Icons.Filled.Memory, null) },
        title = { Text(stringResource(R.string.gpu_notice_title)) },
        text = {
            Text(
                gpuNoticeText(vm),
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(onClick = { vm.dismissGpuNotice() }) { Text(stringResource(R.string.gpu_notice_ok)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    vm.dismissGpuNotice()
                    openTab(LauncherTab.DRIVERS)
                }) { Text(stringResource(R.string.tab_drivers)) }
                TextButton(onClick = {
                    vm.dismissGpuNotice()
                    openTab(LauncherTab.PERFORMANCE)
                }) { Text(stringResource(R.string.tab_performance)) }
            }
        },
    )
}

@Composable
private fun gpuNoticeText(vm: LauncherViewModel): String {
    val g = vm.turnipGpu
    val block = remember(vm.activeDriver) { com.dfdx047.zandatsu.data.RenutSupport.blocker() }
    val gpu = if (g.adreno != 0) "Adreno ${g.adreno}" else vm.gpuName.ifEmpty { vm.socName }
    val recommended = com.dfdx047.zandatsu.drivers.TurnipSupport.recommendedForRenut(g)
    val driver = when {
        !vm.isAdreno && block == null -> stringResource(R.string.gpu_notice_other, gpu)
        !vm.isAdreno -> com.dfdx047.zandatsu.ui.components.renutBlockedText(block!!)
        block != null -> stringResource(R.string.gpu_notice_need_driver, gpu, recommended)
        com.dfdx047.zandatsu.drivers.TurnipSupport.systemAndTurnipOk(g) ->
            stringResource(R.string.gpu_notice_both_ok, gpu, recommended)
        else -> stringResource(R.string.gpu_notice_driver_ok, gpu)
    }
    val tier = remember { com.dfdx047.zandatsu.data.GpuSuggestion.detect().tier }
    val profile = stringResource(
        listOf(R.string.preset_minimum, R.string.preset_light, R.string.preset_balanced, R.string.preset_high,
            R.string.preset_ultra)[tier.coerceIn(0, 4)],
    )
    return driver + "\n\n" + stringResource(R.string.gpu_notice_profile, profile) + "\n\n" +
        stringResource(R.string.gpu_notice_crash)
}

/** Novidades da versao instalada, no idioma do aparelho (strings whats_new_*). */
@Composable
private fun WhatsNewDialog(vm: LauncherViewModel) {
    AlertDialog(
        onDismissRequest = { vm.dismissWhatsNew() },
        icon = { Icon(Icons.Filled.Info, null) },
        title = { Text(stringResource(R.string.whats_new_title, com.dfdx047.zandatsu.BuildConfig.VERSION_NAME)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.whats_new_text), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.whats_new_known_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.whats_new_known_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.dismissWhatsNew() }) { Text(stringResource(R.string.gpu_notice_ok)) }
        },
    )
}

@Composable
private fun UpdateDialog(vm: LauncherViewModel) {
    val info = vm.updateInfo ?: return
    val context = LocalContext.current
    val language = context.resources.configuration.locales[0].language
    AlertDialog(
        onDismissRequest = { vm.showUpdateDialog = false },
        title = { Text(stringResource(R.string.update_title, info.version)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.update_current, com.dfdx047.zandatsu.BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(stringResource(R.string.update_changelog), style = MaterialTheme.typography.titleSmall)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        info.changelog(language).ifBlank { stringResource(R.string.update_no_changelog) },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.downloadUpdate(context) }) {
                Text(stringResource(if (info.apkUrl != null) R.string.update_install else R.string.update_open_page))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.skipUpdate() }) { Text(stringResource(R.string.update_skip)) }
                TextButton(onClick = { vm.showUpdateDialog = false }) { Text(stringResource(R.string.later)) }
            }
        },
    )
}

/**
 * Aviso de erro (crash, jogo nao abriu, driver, ISO corrompida, importacao): o que aconteceu,
 * o que tentar, as ultimas linhas do log e como pedir ajuda no Discord (canal de logs) com o
 * zip dos logs, que o botao "Guardar log" grava onde o jogador quiser.
 */
@Composable
private fun ErrorDialog(vm: LauncherViewModel, report: CrashReport, openTab: (LauncherTab) -> Unit) {
    val context = LocalContext.current
    val saveLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.saveLogTo(context, uri)
    }
    val (title, text) = when (report.kind) {
        ErrorKind.CRASH -> R.string.err_dialog_crash_title to R.string.err_dialog_crash_text
        ErrorKind.NO_BOOT -> R.string.err_dialog_noboot_title to R.string.err_dialog_noboot_text
        ErrorKind.DRIVER_BOOT -> R.string.err_dialog_driver_boot_title to R.string.err_dialog_driver_boot_text
        ErrorKind.DRIVER_INSTALL -> R.string.err_dialog_driver_title to R.string.err_dialog_driver_text
        ErrorKind.BAD_ISO -> R.string.err_dialog_iso_title to R.string.err_dialog_iso_text
        ErrorKind.IMPORT -> R.string.err_dialog_import_title to R.string.err_dialog_import_text
        ErrorKind.GPU_RESET -> R.string.err_dialog_gpu_reset_title to R.string.err_dialog_gpu_reset_text
    }
    AlertDialog(
        onDismissRequest = { vm.dismissError() },
        icon = { Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(title)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
                Text(report.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (report.tail.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text(
                            report.tail,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                if (report.kind == ErrorKind.DRIVER_BOOT) {
                    androidx.compose.material3.Button(onClick = {
                        vm.useSystemDriver()
                        vm.dismissError()
                    }) { Text(stringResource(R.string.err_dialog_use_system_driver)) }
                }
                Text(stringResource(R.string.err_dialog_discord_help), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilledTonalButton(onClick = { saveLog.launch(LogExporter.suggestedName()) }) {
                        Icon(Icons.Filled.Save, null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.err_dialog_save_log))
                    }
                    androidx.compose.material3.OutlinedButton(onClick = {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SwordManApp.DISCORD_URL)),
                        )
                    }) { Text("Discord") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.dismissError() }) { Text(stringResource(R.string.close)) }
        },
        dismissButton = {
            when (report.kind) {
                ErrorKind.DRIVER_BOOT, ErrorKind.DRIVER_INSTALL -> TextButton(onClick = {
                    vm.dismissError()
                    openTab(LauncherTab.DRIVERS)
                }) { Text(stringResource(R.string.tab_drivers)) }
                ErrorKind.CRASH, ErrorKind.NO_BOOT -> TextButton(onClick = {
                    vm.dismissError()
                    openTab(LauncherTab.PERFORMANCE)
                }) { Text(stringResource(R.string.tab_performance)) }
                // 27/10: o jogo parou antes de fechar; jogar de novo continua do ultimo save.
                ErrorKind.GPU_RESET -> TextButton(onClick = {
                    vm.dismissError()
                    vm.play(context)
                }) { Text(stringResource(R.string.err_dialog_play_again)) }
                else -> {}
            }
        },
    )
}
