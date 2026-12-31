// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dfdx047.zandatsu.R
import com.dfdx047.zandatsu.drivers.DriverRepository
import com.dfdx047.zandatsu.pc.PcGame
import com.dfdx047.zandatsu.pc.PcGameActivity
import com.dfdx047.zandatsu.ui.LauncherTab
import com.dfdx047.zandatsu.ui.components.Level
import com.dfdx047.zandatsu.ui.components.Pill
import com.dfdx047.zandatsu.ui.components.SectionCard
import com.dfdx047.zandatsu.ui.components.StatusLine
import com.dfdx047.zandatsu.ui.components.SwordStage
import com.dfdx047.zandatsu.ui.components.color
import com.dfdx047.zandatsu.ui.theme.DfColors
import com.dfdx047.zandatsu.ui.theme.LogoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/**
 * Aba do Port de PC do Metal Gear Rising: Revengeance na launcher Zandatsu (v1.5).
 * Inclui identificacao didatica da versao Steam suportada, verificacao automatica do executavel e DLCs,
 * sincronizacao bidirecional com Documents/MGR/SaveData/GraphicOption, modos de janela/VSync/FPS e HUD.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PcScreen(goTo: (LauncherTab) -> Unit = {}) {
    val c = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var exe by remember {
        mutableStateOf(
            PcGame.exePath(c).ifEmpty {
                PcGame.findExe().orEmpty().also { if (it.isNotEmpty()) PcGame.setExePath(c, it) }
            },
        )
    }
    var driver by remember { mutableStateOf(PcGame.driverDir(c)) }
    var size by remember(exe) { mutableStateOf(PcGame.renderSize(c)) }
    var profile by remember { mutableStateOf(PcGame.profile(c).ifEmpty { PcGame.defaultProfile() }) }
    var fps by remember { mutableIntStateOf(PcGame.fpsCap(c)) }
    var windowMode by remember { mutableIntStateOf(PcGame.windowMode(c)) }
    var vsync by remember { mutableStateOf(PcGame.vsync(c)) }
    var aspectMode by remember { mutableIntStateOf(PcGame.aspectMode(c)) }
    var optsVersion by remember { mutableIntStateOf(0) }
    var fsr by remember { mutableIntStateOf(PcGame.fsrMode(c)) }
    var sharp by remember { mutableStateOf(PcGame.fsrSharpness(c)) }
    var fsrOut by remember { mutableIntStateOf(PcGame.fsrOut(c)) }
    var interp by remember { mutableStateOf(PcGame.frameInterp(c)) }
    var fiQuality by remember { mutableIntStateOf(PcGame.fiQuality(c)) }
    var mt by remember { mutableStateOf(PcGame.multithread(c)) }
    var hudLevel by remember { mutableIntStateOf(PcGame.perfHudLevel(c)) }
    var cutsceneBtn by remember { mutableStateOf(PcGame.cutsceneButton(c)) }
    var compactMenuCtl by remember { mutableStateOf(PcGame.compactMenuControls(c)) }
    var allowUnverified by remember { mutableStateOf(PcGame.allowUnverified(c)) }
    var verification by remember { mutableStateOf<PcGame.ExeVerification?>(null) }
    var verifying by remember { mutableStateOf(false) }
    var pickFeedback by remember { mutableStateOf<Pair<String, Level>?>(null) }

    val pickedOkFmt = stringResource(R.string.pc_import_folder_ok)
    val pickedNotFoundMsg = stringResource(R.string.pc_import_folder_not_found)
    val pickFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val dir = PcGame.resolveTreeUriToDir(uri)
        val foundExe = dir?.let { PcGame.findExeInDir(it, maxDepth = 2) }
        if (foundExe != null) {
            exe = foundExe.absolutePath
            PcGame.setExePath(c, foundExe.absolutePath)
            pickFeedback = String.format(pickedOkFmt, foundExe.parentFile?.name ?: foundExe.name) to Level.OK
        } else {
            pickFeedback = pickedNotFoundMsg to Level.WARN
        }
    }

    // Sincronizacao bidirecional: quando o jogador volta do jogo de PC para a launcher, reler GraphicOption do disco.
    DisposableEffect(lifecycleOwner, exe) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && exe.isNotBlank()) {
                if (PcGame.syncFromGameIfNewer(c, exe)) {
                    size = PcGame.renderSize(c)
                    windowMode = PcGame.windowMode(c)
                }
                optsVersion++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(exe) {
        if (exe.isNotBlank() && PcGame.profile(c).isEmpty() && File(exe).isFile) {
            PcGame.applyProfile(c, exe, PcGame.defaultProfile())
            size = PcGame.renderSize(c)
            profile = PcGame.profile(c)
        }
        verifying = true
        verification = withContext(Dispatchers.IO) { PcGame.verifyInstallation(c, exe) }
        verifying = false
    }

    val access = Environment.isExternalStorageManager()
    val found = exe.isNotEmpty() && File(exe).isFile
    val verifiedOk = verification?.status == PcGame.VerifyStatus.OK
    val canPlay = found && access && (verifiedOk || (allowUnverified && verification?.hasGameData == true))
    val installedDrivers = remember(driver) { DriverRepository.installed() }
    val activeDriverName = installedDrivers.firstOrNull { it.dir.absolutePath == driver }?.name
        ?: stringResource(R.string.sum_system)

    fun custom() {
        profile = "custom"
        PcGame.setProfile(c, "custom")
    }

    val launchGame: () -> Unit = {
        c.startActivity(Intent(c, PcGameActivity::class.java))
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val heroShape = RoundedCornerShape(16.dp)
        val (statusText, statusLevel) = when {
            !access -> stringResource(R.string.pc_status_need_perm) to Level.WARN
            !found -> stringResource(R.string.pc_status_not_found) to Level.WARN
            verifying -> stringResource(R.string.status_checking) to Level.INFO
            verification?.status == PcGame.VerifyStatus.MISMATCH_EXE -> stringResource(R.string.pc_status_mismatch) to Level.WARN
            verification?.status == PcGame.VerifyStatus.MISSING_GAMEDATA -> stringResource(R.string.pc_status_missing_data) to Level.ERROR
            else -> stringResource(R.string.pc_status_ready, activeDriverName) to Level.OK
        }
        SwordStage(
            Modifier
                .fillMaxWidth()
                .height(224.dp)
                .clip(heroShape)
                .border(1.dp, DfColors.Royal, heroShape),
        ) {
            Column(Modifier.align(Alignment.TopStart).padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "METAL GEAR RISING · PC",
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.5.sp),
                    color = DfColors.Steel,
                )
                Text(
                    "REVENGEANCE",
                    style = LogoStyle.copy(fontSize = 28.sp),
                    color = DfColors.Cream,
                    maxLines = 1,
                    softWrap = false,
                )
                Box(Modifier.width(56.dp).height(2.dp).background(DfColors.Gold))
                Spacer(Modifier.height(6.dp))
                Pill(statusText, if (statusLevel == Level.OK) DfColors.Lavender else statusLevel.color())
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, DfColors.Night.copy(alpha = 0.92f))))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Button(
                    onClick = launchGame,
                    enabled = canPlay,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DfColors.Gold, contentColor = Color.White),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.pc_play), style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 2.sp))
                }
            }
        }

        // 1. Versao suportada e verificacao automatica
        SectionCard(
            title = stringResource(R.string.pc_files_title),
            icon = Icons.Filled.Computer,
            subtitle = stringResource(R.string.pc_files_sub),
        ) {
            StatusLine(
                stringResource(R.string.pc_expected_version_info, PcGame.EXE_NAME, PcGame.EXPECTED_EXE_SHA1_SHORT),
                Level.INFO,
            )
            if (!access) {
                StatusLine(stringResource(R.string.pc_perm_warn), Level.WARN)
                Button(onClick = {
                    c.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${c.packageName}")))
                }) { Text(stringResource(R.string.pc_grant_perm)) }
            }
            OutlinedTextField(
                value = exe,
                onValueChange = { exe = it; PcGame.setExePath(c, it) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.pc_exe_field)) },
                singleLine = true,
                supportingText = {
                    Text(
                        when {
                            !found -> stringResource(R.string.pc_status_not_found)
                            verifying -> stringResource(R.string.status_checking)
                            verifiedOk -> stringResource(R.string.pc_verify_ok)
                            verification?.status == PcGame.VerifyStatus.MISSING_GAMEDATA -> stringResource(R.string.pc_verify_missing_gamedata)
                            verification?.status == PcGame.VerifyStatus.MISMATCH_EXE -> stringResource(R.string.pc_verify_mismatch)
                            else -> ""
                        },
                    )
                },
            )
            verification?.let { v ->
                when (v.status) {
                    PcGame.VerifyStatus.OK -> {
                        StatusLine(stringResource(R.string.pc_verify_ok), Level.OK)
                        val dlcTags = buildList {
                            if (v.dlcs.hasSam) add("Jetstream Sam ✓")
                            if (v.dlcs.hasBladeWolf) add("Blade Wolf ✓")
                            if (v.dlcs.hasVrMissions) add("VR Missions ✓")
                            if (v.dlcs.hasCostumes) add(stringResource(R.string.pc_dlc_costumes_ok))
                        }
                        if (dlcTags.isNotEmpty()) {
                            StatusLine(stringResource(R.string.pc_dlcs_detected, dlcTags.joinToString(" · ")), Level.OK)
                        }
                    }
                    PcGame.VerifyStatus.MISMATCH_EXE -> {
                        StatusLine(stringResource(R.string.pc_verify_mismatch_detail, v.exeSize, PcGame.EXPECTED_EXE_SIZE), Level.WARN)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.pc_allow_unverified),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            Switch(checked = allowUnverified, onCheckedChange = { allowUnverified = it; PcGame.setAllowUnverified(c, it) })
                        }
                    }
                    PcGame.VerifyStatus.MISSING_GAMEDATA -> StatusLine(stringResource(R.string.pc_verify_missing_gamedata), Level.ERROR)
                    else -> Unit
                }
            }
            pickFeedback?.let { (msg, lvl) ->
                StatusLine(msg, lvl)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = { pickFolderLauncher.launch(null) }) {
                    Icon(Icons.Filled.FolderOpen, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.pc_import_folder))
                }
                OutlinedButton(onClick = {
                    val detected = PcGame.findExe()
                    if (detected != null) {
                        exe = detected
                        PcGame.setExePath(c, detected)
                        pickFeedback = null
                    } else {
                        pickFeedback = pickedNotFoundMsg to Level.WARN
                    }
                }) {
                    Icon(Icons.Filled.VerifiedUser, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.pc_auto_detect))
                }
                OutlinedButton(onClick = { goTo(LauncherTab.CONTROLS) }) {
                    Icon(Icons.Filled.Gamepad, null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tab_controls))
                }
            }
        }

        // 2. Driver Vulkan
        SectionCard(
            title = stringResource(R.string.pc_driver_title),
            icon = Icons.Filled.Memory,
            subtitle = stringResource(R.string.pc_driver_sub),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = driver.isEmpty(),
                    onClick = { driver = ""; PcGame.setDriverDir(c, "") },
                    label = { Text(stringResource(R.string.sum_system)) },
                )
                installedDrivers.forEach { d ->
                    FilterChip(
                        selected = driver == d.dir.absolutePath,
                        onClick = { driver = d.dir.absolutePath; PcGame.setDriverDir(c, driver) },
                        label = { Text(d.name) },
                    )
                }
            }
            OutlinedButton(onClick = { goTo(LauncherTab.DRIVERS) }) {
                Text(stringResource(R.string.pc_manage_drivers))
            }
        }

        // 3. Desempenho, Resolucao, Janela, VSync, FPS e HUD
        SectionCard(
            title = stringResource(R.string.pc_perf_title),
            icon = Icons.Filled.Speed,
            subtitle = stringResource(R.string.pc_perf_sub),
        ) {
            Text(stringResource(R.string.preset_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PcGame.PROFILES.forEach { p ->
                    FilterChip(
                        selected = profile == p.id,
                        onClick = {
                            PcGame.applyProfile(c, exe, p.id)
                            profile = p.id
                            size = p.render
                            fps = p.fps
                            windowMode = 0
                            optsVersion++
                        },
                        label = { Text(p.label) },
                    )
                }
                FilterChip(selected = profile == "custom", onClick = { custom() }, label = { Text(stringResource(R.string.sum_custom)) })
            }

            Text(stringResource(R.string.pc_resolution_label), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PcGame.RENDER_RESOLUTIONS.forEach { (value, label) ->
                    FilterChip(
                        selected = size == value,
                        onClick = {
                            size = value
                            PcGame.syncRenderSizeToGraphicOption(c, exe, value)
                            custom()
                            optsVersion++
                        },
                        label = { Text(label) },
                    )
                }
            }

            Text(stringResource(R.string.pc_window_mode_label), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0 to R.string.pc_window_fullscreen,
                    2 to R.string.pc_window_borderless,
                    1 to R.string.pc_window_windowed,
                ).forEach { (m, lbl) ->
                    FilterChip(
                        selected = windowMode == m,
                        onClick = {
                            windowMode = m
                            PcGame.syncWindowModeToGraphicOption(c, exe, m)
                            custom()
                            optsVersion++
                        },
                        label = { Text(stringResource(lbl)) },
                    )
                }
            }

            Text(stringResource(R.string.settings_aspect), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to R.string.aspect_original, 1 to R.string.aspect_stretch).forEach { (m, lbl) ->
                    FilterChip(
                        selected = aspectMode == m,
                        onClick = { aspectMode = m; PcGame.setAspectMode(c, m) },
                        label = { Text(stringResource(lbl)) },
                    )
                }
            }

            Text(stringResource(R.string.pc_fps_cap_label), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "60", 45 to "45", 30 to "30").forEach { (v, l) ->
                    FilterChip(
                        selected = fps == v,
                        onClick = { fps = v; PcGame.setFpsCap(c, v); custom() },
                        label = { Text(l) },
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.pc_vsync_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.pc_vsync_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = vsync, onCheckedChange = { vsync = it; PcGame.setVsync(c, it) })
            }

            Text(stringResource(R.string.pc_cpu_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(mt, { mt = true; PcGame.setMultithread(c, true) }, { Text(stringResource(R.string.pc_cpu_mt)) })
                FilterChip(!mt, { mt = false; PcGame.setMultithread(c, false) }, { Text(stringResource(R.string.pc_cpu_single)) })
            }

            Text(stringResource(R.string.pc_fi_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!interp, { interp = false; PcGame.setFrameInterp(c, false) }, { Text(stringResource(R.string.off)) })
                FilterChip(interp, { interp = true; PcGame.setFrameInterp(c, true) }, { Text(stringResource(R.string.on) + " (2×)") })
            }
            if (interp) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to R.string.q_low, 1 to R.string.q_medium, 2 to R.string.q_high).forEach { (q, lbl) ->
                        FilterChip(fiQuality == q, { fiQuality = q; PcGame.setFiQuality(c, q) }, { Text(stringResource(lbl)) })
                    }
                }
            }

            Text(stringResource(R.string.pc_upscale_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to R.string.pc_upscale_bilinear, 1 to R.string.pc_upscale_fsr1, 2 to R.string.pc_upscale_cas).forEach { (v, l) ->
                    FilterChip(fsr == v, { fsr = v; PcGame.setFsrMode(c, v) }, { Text(stringResource(l)) })
                }
            }
            if (fsr != 0) {
                Text(stringResource(R.string.pc_upscale_sharpness, (sharp * 100).roundToInt()), style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = sharp,
                    onValueChange = { sharp = (it * 10).roundToInt() / 10f },
                    valueRange = 0f..1f,
                    steps = 9,
                    onValueChangeFinished = { PcGame.setFsrSharpness(c, sharp) },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to R.string.pc_upscale_output_screen, 720 to R.string.pc_upscale_output_720).forEach { (v, l) ->
                        FilterChip(fsrOut == v, { fsrOut = v; PcGame.setFsrOut(c, v) }, { Text(stringResource(l)) })
                    }
                }
            }

            Text(stringResource(R.string.pc_hud_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to R.string.fps_meter_off, 1 to R.string.fps_meter_simple, 2 to R.string.fps_meter_full).forEach { (lvl, lbl) ->
                    FilterChip(hudLevel == lvl, { hudLevel = lvl; PcGame.setPerfHudLevel(c, lvl) }, { Text(stringResource(lbl)) })
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.pc_cutscene_btn_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.pc_cutscene_btn_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = cutsceneBtn, onCheckedChange = { cutsceneBtn = it; PcGame.setCutsceneButton(c, it) })
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.pc_compact_menu_ctl_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.pc_compact_menu_ctl_sub), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = compactMenuCtl, onCheckedChange = { compactMenuCtl = it; PcGame.setCompactMenuControls(c, it) })
            }
        }

        // 4. Opcoes graficas nativas do menu do jogo (GraphicOption - sincronizacao bidirecional)
        if (found) {
            SectionCard(
                title = stringResource(R.string.pc_graphic_opt_title),
                icon = Icons.Filled.Tune,
                subtitle = stringResource(R.string.pc_graphic_opt_sub),
            ) {
                androidx.compose.runtime.key(optsVersion) {
                    GameGraphicOptions(
                        exe = exe,
                        onSyncWindowMode = { wm -> windowMode = wm },
                        onSyncRenderSize = { rs -> size = rs },
                        onChange = { custom() },
                    )
                }
            }
        }

        Button(
            onClick = launchGame,
            enabled = canPlay,
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DfColors.Gold, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
        ) {
            Icon(Icons.Filled.PlayArrow, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.pc_play), style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 2.sp))
        }
        Spacer(Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameGraphicOptions(
    exe: String,
    onSyncWindowMode: (Int) -> Unit,
    onSyncRenderSize: (String) -> Unit,
    onChange: () -> Unit,
) {
    val c = LocalContext.current
    var v by remember(exe) { mutableStateOf(PcGame.readGraphicOptions(exe)) }
    var saveStatus by remember(exe) { mutableStateOf("") }
    val savedOk = stringResource(R.string.pc_graphic_opt_saved)
    val savedErr = stringResource(R.string.pc_graphic_opt_error)

    fun set(i: Int, x: Int) {
        val next = v.copyOf().also { it[i] = x }
        v = next
        val ok = runCatching { PcGame.writeGraphicOptionsTracked(c, exe, next) }.getOrDefault(false)
        if (ok) {
            if (i == 6) {
                val wm = if (x == 1) 1 else 0
                PcGame.setWindowMode(c, wm)
                onSyncWindowMode(wm)
            }
            if (i == 0) {
                val mapped = listOf("640x360", "854x480", "960x540", "1280x720", "1600x900", "1920x1080").getOrNull(x)
                if (mapped != null) {
                    PcGame.setRenderSize(c, mapped)
                    onSyncRenderSize(mapped)
                }
            }
        }
        saveStatus = if (ok) savedOk else savedErr
        onChange()
    }

    @Composable
    fun row(label: String, i: Int, options: List<Pair<Int, String>>) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (x, l) -> FilterChip(v[i] == x, { set(i, x) }, { Text(l) }) }
        }
    }

    if (saveStatus.isNotEmpty()) {
        StatusLine(saveStatus, if (saveStatus == savedOk) Level.OK else Level.ERROR)
    }

    row(
        stringResource(R.string.pc_opt_msaa),
        7,
        listOf(0 to stringResource(R.string.off), 1 to "2×", 2 to "4×"),
    )
    row(
        stringResource(R.string.settings_aniso),
        1,
        listOf(0 to stringResource(R.string.off), 1 to "2×", 2 to "4×", 3 to "8×", 4 to "16×"),
    )
    row(
        stringResource(R.string.pc_opt_motion_blur),
        2,
        listOf(0 to stringResource(R.string.on), 1 to stringResource(R.string.off)),
    )
    row(
        stringResource(R.string.q_shadows),
        3,
        listOf(0 to stringResource(R.string.q_low), 1 to stringResource(R.string.q_medium), 2 to stringResource(R.string.q_high)),
    )
    row(
        stringResource(R.string.pc_opt_zangeki),
        8,
        listOf(0 to stringResource(R.string.q_low), 1 to stringResource(R.string.q_medium), 2 to stringResource(R.string.q_high)),
    )
    row(
        stringResource(R.string.pc_opt_zantime),
        9,
        listOf(0 to stringResource(R.string.q_low), 1 to stringResource(R.string.q_medium), 2 to stringResource(R.string.q_high)),
    )

    Text(stringResource(R.string.pc_opt_brightness, v[4]), style = MaterialTheme.typography.labelLarge)
    Slider(
        value = v[4].coerceIn(0, 10).toFloat(),
        onValueChange = { set(4, it.roundToInt().coerceIn(0, 10)) },
        valueRange = 0f..10f,
        steps = 9,
    )
}
