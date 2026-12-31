// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.data

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

data class AchievementItem(
    val id: Int,
    val imageId: Int,
    val label: String,
    val description: String,
    val unachieved: String,
    val gamerscore: Int,
    val flags: Int,
    val unlocked: Boolean,
    val unlockedAtMs: Long?,
    val iconFile: File? = null,
) {
    /** Xbox 360 XACHIEVEMENT_DETAILS_SHOWUNACHIEVED (bit 3 = 0x8): quando ausente, e uma conquista secreta. */
    val isSecret: Boolean get() = (flags and 0x00000008) == 0

    fun formattedDate(): String? {
        val ms = unlockedAtMs ?: return null
        if (ms <= 0L) return null
        return try {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()).format(Date(ms))
        } catch (_: Exception) {
            null
        }
    }
}

data class AchievementsSummary(
    val items: List<AchievementItem>,
    val gameInstalled: Boolean,
) {
    val totalCount: Int get() = items.size
    val unlockedCount: Int get() = items.count { it.unlocked }
    val totalScore: Int get() = items.sumOf { it.gamerscore }
    val unlockedScore: Int get() = items.filter { it.unlocked }.sumOf { it.gamerscore }
    val percent: Int get() = if (totalCount == 0) 0 else (unlockedCount * 100) / totalCount
}

/**
 * Conquistas (issue #91 + v1.5):
 * - Le os metadados e icones PNG XDBF diretamente do default.xex do jogador (via libmain.so, com cache em cacheDir).
 * - Sincroniza o estado desbloqueado gravado pelo runtime 360 e pela versao de PC em
 *   `<appDir>/mgr/achievements/4B4E080A.toml` (sobrevive a `adb install -r`).
 */
object AchievementsRepo {
    private const val TITLE_ID = "4B4E080A"
    private const val FILETIME_EPOCH_DIFF = 116444736000000000L

    private fun iconsDir(): File = File(AppPaths.cacheDir, "ach_icons")

    fun iconFileFor(imageId: Int): File? {
        if (imageId <= 0) return null
        val f = File(iconsDir(), "$imageId.png")
        return if (f.isFile) f else null
    }

    private fun xLanguageForLocale(context: Context): Int {
        val lang = try {
            context.resources.configuration.locales[0].language.lowercase(Locale.ROOT)
        } catch (_: Exception) {
            Locale.getDefault().language.lowercase(Locale.ROOT)
        }
        return when (lang) {
            "en" -> 1
            "ja" -> 2
            "de" -> 3
            "fr" -> 4
            "es" -> 5
            "it" -> 6
            "ko" -> 7
            "pt" -> 9
            "zh" -> 10
            "pl" -> 11
            "ru" -> 12
            else -> 1
        }
    }

    private fun ensureIconsExtracted(xex: File) {
        val dir = iconsDir()
        val stamp = File(dir, ".stamp_${xex.length()}_${xex.lastModified()}")
        if (stamp.isFile) return
        val count = GameLib.extractAchievementIcons(xex, dir)
        if (count > 0) {
            runCatching {
                dir.listFiles { _, n -> n.startsWith(".stamp_") }?.forEach { it.delete() }
                stamp.writeText(count.toString())
            }
        }
    }

    private fun loadMetadataJson(context: Context, xex: File): String? {
        val langId = xLanguageForLocale(context)
        val cacheName = "achievements_v2_${langId}_${xex.length()}_${xex.lastModified()}.json"
        val cacheFile = File(AppPaths.cacheDir, cacheName)
        if (cacheFile.isFile && cacheFile.length() > 2) {
            ensureIconsExtracted(xex)
            runCatching { return cacheFile.readText() }
        }
        val json = GameLib.readAchievementsJson(xex, langId) ?: return null
        ensureIconsExtracted(xex)
        if (json.length > 2) {
            runCatching {
                AppPaths.cacheDir.listFiles { _, name -> name.startsWith("achievements_") && name.endsWith(".json") }
                    ?.forEach { it.delete() }
                cacheFile.writeText(json)
            }
        }
        return json
    }

    fun unlockFile(): File = File(AppPaths.appDir, "mgr/achievements/$TITLE_ID.toml")

    /** Grava imediatamente um desbloqueio (usado pela versao de PC ou sincronizacao local) sem perder os existentes. */
    fun recordUnlock(id: Int, unlockedAtMs: Long = System.currentTimeMillis()): Boolean {
        if (id <= 0) return false
        val current = loadUnlockedMap().toMutableMap()
        if (current.containsKey(id)) return false
        current[id] = unlockedAtMs
        val target = unlockFile()
        target.parentFile?.mkdirs()
        val sb = StringBuilder("# Achievement unlock state - managed by Zandatsu\n\n")
        for ((aid, ms) in current) {
            val ft = if (ms > 0L) ms * 10_000L + FILETIME_EPOCH_DIFF else System.currentTimeMillis() * 10_000L + FILETIME_EPOCH_DIFF
            sb.append("[unlocked.").append(aid).append("]\nfiletime = ").append(ft).append("\n\n")
        }
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(sb.toString())
        if (!tmp.renameTo(target)) {
            target.writeText(sb.toString())
            tmp.delete()
        }
        return true
    }

    fun loadUnlockedMap(): Map<Int, Long> {
        val candidates = listOf(
            unlockFile(),
            File(AppPaths.gameDir, "achievements/$TITLE_ID.toml"),
            File(AppPaths.appDir, "achievements/$TITLE_ID.toml"),
        )
        val out = LinkedHashMap<Int, Long>()
        for (f in candidates) {
            if (!f.isFile) continue
            val map = runCatching { TomlLite.read(f) }.getOrNull() ?: continue
            // Formato atual do SDK: [unlocked.<id>]\nfiletime = <u64> -> TomlLite achata para "unlocked_<id>_filetime".
            for ((k, v) in map) {
                if (k.startsWith("unlocked_") && k.endsWith("_filetime")) {
                    val id = k.removePrefix("unlocked_").removeSuffix("_filetime").toIntOrNull() ?: continue
                    val ft = (v as? TomlLite.Value.Num)?.v ?: 0L
                    val ms = if (ft > FILETIME_EPOCH_DIFF) (ft - FILETIME_EPOCH_DIFF) / 10_000L else 0L
                    out[id] = maxOf(out[id] ?: 0L, ms)
                } else if (k == "unlocked" && v is TomlLite.Value.Raw) {
                    Regex("\\d+").findAll(v.v).forEach { m ->
                        m.value.toIntOrNull()?.let { id -> out.putIfAbsent(id, 0L) }
                    }
                }
            }
        }
        return out
    }

    fun load(context: Context): AchievementsSummary {
        val xex = AppPaths.xexFile
        if (!xex.isFile) return AchievementsSummary(emptyList(), gameInstalled = false)
        val json = loadMetadataJson(context, xex) ?: return AchievementsSummary(emptyList(), gameInstalled = true)
        val unlocked = loadUnlockedMap()
        val list = ArrayList<AchievementItem>()
        runCatching {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optInt("id", 0)
                val imageId = o.optInt("imageId", 0)
                val isUnlocked = unlocked.containsKey(id)
                val ms = unlocked[id]?.takeIf { it > 0L }
                list += AchievementItem(
                    id = id,
                    imageId = imageId,
                    label = o.optString("label", "#$id").ifBlank { "#$id" },
                    description = o.optString("desc", ""),
                    unachieved = o.optString("unachieved", ""),
                    gamerscore = o.optInt("score", 0),
                    flags = o.optInt("flags", 0),
                    unlocked = isUnlocked,
                    unlockedAtMs = ms,
                    iconFile = iconFileFor(imageId),
                )
            }
        }
        return AchievementsSummary(list, gameInstalled = true)
    }
}
