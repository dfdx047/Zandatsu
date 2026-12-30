// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.pc

import android.content.Context
import android.os.ParcelFileDescriptor
import android.system.Os
import org.json.JSONObject
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Port de PC do Metal Gear Rising: Revengeance (x86->ARM64 DFDRecomp + DXVK 2.7.1 Native).
 *
 * v1.5:
 * - Identificacao e verificacao automatica da versao de PC suportada (Steam build, 26.347.008 bytes,
 *   SHA-1 ad6750825e2158a9e5cbaf31f90d23c9e4948746, pasta GameData/ com DLCs integradas).
 * - Sincronizacao bidirecional Launcher <-> Jogo de Documents/MGR/SaveData/GraphicOption.
 * - Controle de modo de janela (Fullscreen / Borderless / Windowed), VSync, limite de FPS e idioma PT-BR/EN/ES.
 */
object PcGame {
    private const val PREFS = "pc_game"
    const val EXE_NAME = "METAL GEAR RISING REVENGEANCE.exe"
    const val EXPECTED_EXE_SIZE = 26_347_008L
    const val EXPECTED_EXE_SHA1_SHORT = "ad6750825e21"
    const val EXPECTED_KEY_SHA256 = "6366556f4caf368a37941cd18ec04640e040c0ec13021b8f05a25b10fec704ce"

    class PcException(msg: String) : Exception(msg)

    enum class VerifyStatus { NOT_FOUND, OK, MISMATCH_EXE, MISSING_GAMEDATA, ERROR }

    data class DlcInventory(
        val hasSam: Boolean = false,
        val hasBladeWolf: Boolean = false,
        val hasVrMissions: Boolean = false,
        val hasCostumes: Boolean = false,
    ) {
        val count: Int get() = listOf(hasSam, hasBladeWolf, hasVrMissions, hasCostumes).count { it }
    }

    data class ExeVerification(
        val status: VerifyStatus,
        val exeSize: Long = 0L,
        val keyMatched: Boolean = false,
        val hasGameData: Boolean = false,
        val dlcs: DlcInventory = DlcInventory(),
        val detail: String = "",
    )

    @Suppress("DEPRECATION")
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_MULTI_PROCESS)

    /** Caminho do exe do jogador (pasta do jogo de PC com GameData ao lado). */
    fun exePath(c: Context): String = prefs(c).getString("exe", "").orEmpty()
    fun setExePath(c: Context, path: String) = prefs(c).edit().putString("exe", path).apply()

    /** Permite continuar mesmo quando o exe diverge (ex.: patch/mod de comunidade). */
    fun allowUnverified(c: Context): Boolean = prefs(c).getBoolean("allow_unverified", false)
    fun setAllowUnverified(c: Context, v: Boolean) = prefs(c).edit().putBoolean("allow_unverified", v).apply()

    /** "" = driver do sistema; senao a pasta de um driver instalado (aba Drivers). Nunca muda sozinho. */
    fun driverDir(c: Context): String = prefs(c).getString("driver", "").orEmpty()
    fun setDriverDir(c: Context, dir: String) = prefs(c).edit().putString("driver", dir).apply()

    /** Tamanho dos buffers da janela ("" = nativa), ex. "960x540": resolucao livre, o compositor escala. */
    fun renderSize(c: Context): String = prefs(c).getString("render", "1280x720").orEmpty()
    fun setRenderSize(c: Context, size: String) = prefs(c).edit().putString("render", size).apply()

    /** Modo de janela: 0 = Fullscreen, 1 = Windowed, 2 = Borderless (sincronizado com GraphicOption[6]). */
    fun windowMode(c: Context): Int = prefs(c).getInt("window_mode", 0).coerceIn(0, 2)
    fun setWindowMode(c: Context, mode: Int) = prefs(c).edit().putInt("window_mode", mode.coerceIn(0, 2)).apply()

    /** VSync no DXVK: true = FIFO (sem tearing, pacing suave), false = Mailbox/Immediate. */
    fun vsync(c: Context): Boolean = prefs(c).getBoolean("vsync", true)
    fun setVsync(c: Context, v: Boolean) = prefs(c).edit().putBoolean("vsync", v).apply()

    /** Proporcao de tela no PC: 0 = 16:9 (original), 1 = Preencher tela (Stretch). */
    fun aspectMode(c: Context): Int = prefs(c).getInt("aspect_mode", 0).coerceIn(0, 1)
    fun setAspectMode(c: Context, v: Int) = prefs(c).edit().putInt("aspect_mode", v.coerceIn(0, 1)).apply()

    /** Todas as resolucoes livres de PC suportadas pelo DXVK/D3D9 bridge (com escala de hardware na tela). */
    val RENDER_RESOLUTIONS: List<Pair<String, String>> = listOf(
        "" to "Native",
        "640x360" to "360p",
        "800x450" to "450p",
        "854x480" to "480p",
        "960x540" to "540p",
        "1024x576" to "576p",
        "1152x648" to "648p",
        "1280x720" to "720p",
        "1600x900" to "900p",
        "1920x1080" to "1080p",
    )

    /** Mapeamento bidirecional entre indice interno GraphicOption[0] e MGR_RENDER_SIZE. */
    private val GRAPHIC_RES_TO_SIZE = mapOf(
        0 to "640x360",
        1 to "854x480",
        2 to "960x540",
        3 to "1280x720",
        4 to "1600x900",
        5 to "1920x1080",
    )
    private val SIZE_TO_GRAPHIC_RES = GRAPHIC_RES_TO_SIZE.entries.associate { (k, v) -> v to k }

    /**
     * Opcoes graficas do proprio jogo: Documents/MGR/SaveData/GraphicOption na pasta do jogo, 12 x uint32 LE.
     *   0 = resolucao interna do menu do jogo (0..5)
     *   1 = filtro de textura (0=Off, 1=Aniso 2x, 2=Aniso 4x, 3=Aniso 8x, 4=Aniso 16x)
     *   2 = motion blur (0=Ligado, 1=Desligado)
     *   3 = qualidade das sombras (0=Baixa, 1=Media, 2=Alta)
     *   4 = brilho (0..10, padrao 5)
     *   6 = modo de tela (0=Fullscreen, 1=Windowed)
     *   7 = MSAA / Antialiasing (0=Off, 1=2x, 2=4x)
     *   8 = zangeki / cortes (0=Baixo, 1=Medio, 2=Alto)
     *   9 = zantime / tempo de corte (0=Baixo, 1=Medio, 2=Alto)
     */
    fun graphicOptionFile(exe: String) = File(File(exe).parentFile, "Documents/MGR/SaveData/GraphicOption")
    val GRAPHIC_DEFAULT = intArrayOf(3, 1, 1, 1, 5, 0, 0, 0, 1, 0, 0, 0)

    fun readGraphicOptions(exe: String): IntArray {
        val f = graphicOptionFile(exe)
        if (!f.isFile || f.length() != 48L) return GRAPHIC_DEFAULT.copyOf()
        val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        return IntArray(12) { b.getInt(it * 4) }
    }

    fun writeGraphicOptions(exe: String, v: IntArray): Boolean {
        val f = graphicOptionFile(exe)
        f.parentFile?.mkdirs()
        val b = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
        v.forEach { b.putInt(it) }
        val bytes = b.array()
        f.writeBytes(bytes)
        return f.length() == 48L && f.readBytes().contentEquals(bytes)
    }

    /**
     * Sincronizacao bidirecional Launcher <-> Jogo:
     * Chamado quando a launcher retoma apos fechar o jogo de PC. Se o arquivo GraphicOption foi modificado
     * pelo menu grafico dentro do jogo (mtime mais recente que o ultimo gravado pela launcher), importa
     * resolucao e modo de tela de volta para as preferencias da launcher sem sobrescrever nada.
     */
    fun syncFromGameIfNewer(c: Context, exe: String): Boolean {
        if (exe.isBlank()) return false
        val f = graphicOptionFile(exe)
        if (!f.isFile || f.length() != 48L) return false
        val lastKnown = prefs(c).getLong("graphic_opt_mtime", 0L)
        val mtime = f.lastModified()
        if (mtime <= lastKnown) return false
        val opts = readGraphicOptions(exe)
        GRAPHIC_RES_TO_SIZE[opts[0]]?.let { setRenderSize(c, it) }
        val inGameWindowed = opts[6] == 1
        val curWinMode = windowMode(c)
        if (inGameWindowed && curWinMode == 0) {
            setWindowMode(c, 1)
        } else if (!inGameWindowed && curWinMode == 1) {
            setWindowMode(c, 0)
        }
        prefs(c).edit().putLong("graphic_opt_mtime", mtime).apply()
        return true
    }

    /** Atualiza GraphicOption e marca o mtime gravado pela launcher (evita eco no proximo sync). */
    fun writeGraphicOptionsTracked(c: Context, exe: String, v: IntArray): Boolean {
        val ok = writeGraphicOptions(exe, v)
        if (ok) {
            val f = graphicOptionFile(exe)
            prefs(c).edit().putLong("graphic_opt_mtime", f.lastModified()).apply()
        }
        return ok
    }

    fun syncRenderSizeToGraphicOption(c: Context, exe: String, size: String) {
        setRenderSize(c, size)
        if (exe.isBlank() || !File(exe).isFile) return
        val idx = SIZE_TO_GRAPHIC_RES[size] ?: return
        runCatching {
            val v = readGraphicOptions(exe)
            if (v[0] != idx) {
                v[0] = idx
                writeGraphicOptionsTracked(c, exe, v)
            }
        }
    }

    fun syncWindowModeToGraphicOption(c: Context, exe: String, mode: Int) {
        setWindowMode(c, mode)
        if (exe.isBlank() || !File(exe).isFile) return
        val gameFlag = if (mode == 1) 1 else 0  // 0 = Fullscreen/Borderless, 1 = Windowed
        runCatching {
            val v = readGraphicOptions(exe)
            if (v[6] != gameFlag) {
                v[6] = gameFlag
                writeGraphicOptionsTracked(c, exe, v)
            }
        }
    }

    /** Verifica o executavel e a estrutura GameData/DLCs da copia de PC do jogador. */
    fun verifyInstallation(c: Context, exePath: String): ExeVerification {
        if (exePath.isBlank()) return ExeVerification(VerifyStatus.NOT_FOUND)
        val exe = File(exePath)
        if (!exe.isFile) return ExeVerification(VerifyStatus.NOT_FOUND)
        val dir = exe.parentFile ?: return ExeVerification(VerifyStatus.ERROR)
        val gd = File(dir, "GameData")
        val hasGameData = File(gd, "data000.cpk").isFile && File(gd, "data001.cpk").isFile
        val dlcs = DlcInventory(
            hasSam = File(gd, "data107.cpk").isFile,
            hasBladeWolf = File(gd, "data108.cpk").isFile,
            hasVrMissions = File(gd, "data106.cpk").isFile,
            hasCostumes = File(gd, "data104.cpk").isFile || File(gd, "data105.cpk").isFile,
        )
        val expectedKey = runCatching {
            JSONObject(c.assets.open("libmgrpc.json").bufferedReader().readText()).getString("key_sha256")
        }.getOrDefault(EXPECTED_KEY_SHA256)
        val actualKey = runCatching {
            val k = textKey(exe)
            MessageDigest.getInstance("SHA-256").digest(k).joinToString("") { "%02x".format(it) }
        }.getOrNull()
        val keyOk = actualKey != null && actualKey.equals(expectedKey, ignoreCase = true)
        return when {
            !hasGameData -> ExeVerification(
                VerifyStatus.MISSING_GAMEDATA, exe.length(), keyOk, false, dlcs,
                "GameData/data000.cpk missing",
            )
            !keyOk -> ExeVerification(
                VerifyStatus.MISMATCH_EXE, exe.length(), false, true, dlcs,
                "size=${exe.length()} (expected $EXPECTED_EXE_SIZE)",
            )
            else -> ExeVerification(VerifyStatus.OK, exe.length(), true, true, dlcs, "Steam PC build verified")
        }
    }

    /** Limite de fps (MGR_FPS_CAP): 0 = o do jogo (60). */
    fun fpsCap(c: Context): Int = prefs(c).getInt("fps_cap", 0)
    fun setFpsCap(c: Context, v: Int) = prefs(c).edit().putInt("fps_cap", v).apply()

    fun fsrMode(c: Context): Int = prefs(c).getInt("fsr", 0)
    fun setFsrMode(c: Context, v: Int) = prefs(c).edit().putInt("fsr", v).apply()
    fun fsrSharpness(c: Context): Float = prefs(c).getFloat("fsr_sharpness", 0.8f)
    fun setFsrSharpness(c: Context, v: Float) = prefs(c).edit().putFloat("fsr_sharpness", v).apply()
    fun fsrOut(c: Context): Int = prefs(c).getInt("fsr_out", 0)
    fun setFsrOut(c: Context, v: Int) = prefs(c).edit().putInt("fsr_out", v).apply()
    fun frameInterp(c: Context): Boolean = prefs(c).getBoolean("frame_interp", false)
    fun setFrameInterp(c: Context, v: Boolean) = prefs(c).edit().putBoolean("frame_interp", v).apply()
    fun fiQuality(c: Context): Int = prefs(c).getInt("fi_quality", 0)
    fun setFiQuality(c: Context, v: Int) = prefs(c).edit().putInt("fi_quality", v).apply()

    /** HUD de desempenho no jogo: 0 = Desligado, 1 = Simples (FPS/ms), 2 = Completo. */
    fun perfHudLevel(c: Context): Int = prefs(c).getInt("perf_hud", 1)
    fun setPerfHudLevel(c: Context, v: Int) = prefs(c).edit().putInt("perf_hud", v.coerceIn(0, 2)).apply()

    /** Botao discreto no canto da tela para pausar e pular cutscenes. */
    fun cutsceneButton(c: Context): Boolean = prefs(c).getBoolean("cutscene_btn", true)
    fun setCutsceneButton(c: Context, v: Boolean) = prefs(c).edit().putBoolean("cutscene_btn", v).apply()

    /** Controles compactos de menu visiveis nos menus de PC (opcional: alem do toque direto). */
    fun compactMenuControls(c: Context): Boolean = prefs(c).getBoolean("pc_compact_menu_ctl", true)
    fun setCompactMenuControls(c: Context, v: Boolean) = prefs(c).edit().putBoolean("pc_compact_menu_ctl", v).apply()

    fun dxvkPresentEnv(c: Context, displayHz: Int): List<Pair<String, String>> = listOf(
        "DXVK_FSR" to fsrMode(c).toString(),
        "DXVK_FSR_SHARPNESS" to String.format(java.util.Locale.ROOT, "%.2f", fsrSharpness(c)),
        "DXVK_FSR_OUT" to fsrOut(c).toString(),
        "DXVK_FI" to (if (frameInterp(c)) "1" else "0"),
        "DXVK_FI_QUALITY" to fiQuality(c).toString(),
        "DXVK_FI_HZ" to displayHz.toString(),
    )

    fun multithread(c: Context): Boolean = prefs(c).getBoolean("multithread", true)
    fun setMultithread(c: Context, v: Boolean) = prefs(c).edit().putBoolean("multithread", v).apply()

    fun profile(c: Context): String = prefs(c).getString("profile", "").orEmpty()
    fun setProfile(c: Context, v: String) = prefs(c).edit().putString("profile", v).apply()

    class Profile(val id: String, val label: String, val render: String, val fps: Int, val opts: Map<Int, Int>)
    val PROFILES = listOf(
        Profile("baixo", "Low (480p)", "854x480", 0, mapOf(0 to 1, 1 to 0, 2 to 1, 3 to 0, 6 to 0, 7 to 0, 8 to 0, 9 to 0)),
        Profile("fraco", "Performance (540p)", "960x540", 0, mapOf(0 to 2, 1 to 0, 2 to 1, 3 to 0, 6 to 0, 7 to 0, 8 to 0, 9 to 0)),
        Profile("medio", "Medium (720p)", "1280x720", 0, mapOf(0 to 3, 1 to 1, 2 to 1, 3 to 1, 6 to 0, 7 to 0, 8 to 1, 9 to 0)),
        Profile("alto", "High (1080p)", "1920x1080", 0, mapOf(0 to 5, 1 to 2, 2 to 0, 3 to 2, 6 to 0, 7 to 1, 8 to 2, 9 to 1)),
    )

    fun defaultProfile(): String {
        val soc = (android.os.Build.SOC_MODEL ?: "").uppercase()
        val weak = listOf("SM6115", "SM6125", "SM6225", "SM4350", "SM4375", "SM4450", "MT67", "UMS", "T6", "T7")
        return if (weak.any { soc.startsWith(it) } || Runtime.getRuntime().availableProcessors() <= 6) "fraco" else "medio"
    }

    fun applyProfile(c: Context, exe: String, id: String) {
        val p = PROFILES.firstOrNull { it.id == id } ?: return
        setProfile(c, id)
        setRenderSize(c, p.render)
        setFpsCap(c, p.fps)
        setWindowMode(c, 0)
        if (exe.isNotEmpty() && File(exe).isFile) runCatching {
            val v = readGraphicOptions(exe)
            p.opts.forEach { (i, x) -> v[i] = x }
            writeGraphicOptionsTracked(c, exe, v)
        }
    }

    fun available(c: Context): Boolean = try { c.assets.open("libmgrpc.json").close(); true } catch (_: Exception) { false }

    /** Procura a pasta do jogo de PC no armazenamento interno/SD. */
    fun findExe(): String? {
        val roots = File("/storage").listFiles().orEmpty().toList() + File("/sdcard")
        val subpaths = listOf(
            "MGRPC/$EXE_NAME",
            "MGR/$EXE_NAME",
            "Games/MGR/$EXE_NAME",
            "Games/MGRPC/$EXE_NAME",
            "Download/MGR/$EXE_NAME",
            "Download/MGRPC/$EXE_NAME",
            "Download/Metal gear rising revengeace/$EXE_NAME",
        )
        for (root in roots) {
            for (sub in subpaths) {
                val f = File(root, sub)
                if (f.isFile) return f.absolutePath
            }
        }
        return null
    }

    /** Converte a URI retornada pelo seletor de pastas do Android (SAF OpenDocumentTree) em caminho real. */
    fun resolveTreeUriToDir(uri: android.net.Uri): File? {
        val docId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        if (docId.startsWith("raw:")) return File(docId.removePrefix("raw:"))
        val sep = docId.indexOf(':')
        if (sep < 0) return null
        val vol = docId.substring(0, sep)
        val rel = docId.substring(sep + 1).trimStart('/')
        return when {
            vol.equals("primary", ignoreCase = true) -> {
                val base = android.os.Environment.getExternalStorageDirectory()
                if (rel.isEmpty()) base else File(base, rel)
            }
            vol.equals("home", ignoreCase = true) -> {
                val base = File(android.os.Environment.getExternalStorageDirectory(), "Documents")
                if (rel.isEmpty()) base else File(base, rel)
            }
            else -> {
                val base = File("/storage", vol)
                if (rel.isEmpty()) base else File(base, rel)
            }
        }
    }

    /** Procura METAL GEAR RISING REVENGEANCE.exe dentro da pasta escolhida (ou ate [maxDepth] subpastas). */
    fun findExeInDir(dir: File, maxDepth: Int = 2): File? {
        if (!dir.isDirectory) return null
        val direct = File(dir, EXE_NAME)
        if (direct.isFile) return direct
        val children = dir.listFiles().orEmpty()
        children.firstOrNull { it.isFile && it.name.equals(EXE_NAME, ignoreCase = true) }?.let { return it }
        if (maxDepth <= 0) return null
        for (sub in children) {
            if (!sub.isDirectory) continue
            if (sub.name.equals("GameData", ignoreCase = true) || sub.name.startsWith(".")) continue
            findExeInDir(sub, maxDepth - 1)?.let { return it }
        }
        return null
    }

    /** SHA-256 da seccao .text do PE (a mesma conta do pack-libmgr.py). */
    fun textKey(exe: File): ByteArray {
        RandomAccessFile(exe, "r").use { f ->
            fun u16(at: Long): Int { f.seek(at); return f.read() or (f.read() shl 8) }
            fun u32(at: Long): Long {
                f.seek(at)
                val b = ByteArray(4)
                f.readFully(b)
                return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
            }
            val pe = u32(0x3c)
            val sections = u16(pe + 6)
            val table = pe + 24 + u16(pe + 20)
            for (i in 0 until sections) {
                val at = table + 40L * i
                f.seek(at)
                val name = ByteArray(8)
                f.readFully(name)
                if (String(name).trimEnd('\u0000') != ".text") continue
                val size = u32(at + 16)
                val raw = u32(at + 20)
                val md = MessageDigest.getInstance("SHA-256")
                f.seek(raw)
                val buf = ByteArray(1 shl 20)
                var left = size
                while (left > 0) {
                    val n = f.read(buf, 0, minOf(left, buf.size.toLong()).toInt())
                    if (n <= 0) break
                    md.update(buf, 0, n)
                    left -= n
                }
                return md.digest()
            }
        }
        throw PcException("executavel sem seccao .text: ${exe.name}")
    }

    fun decryptToMemfd(c: Context, exe: File, onProgress: (Long, Long) -> Unit = { _, _ -> }): Int {
        val meta = JSONObject(c.assets.open("libmgrpc.json").bufferedReader().readText())
        val key = textKey(exe)
        val sha = MessageDigest.getInstance("SHA-256").digest(key).joinToString("") { "%02x".format(it) }
        if (sha != meta.getString("key_sha256")) {
            throw PcException("executavel nao suportado (esperado SHA-1 ${meta.getString("exe_sha1").take(12)})")
        }
        val fd = Os.memfd_create("libmgrpc.so", 0)
        val keep = ParcelFileDescriptor.dup(fd).detachFd()
        val magic = c.assets.open("libmgrpc.zdat").use { s -> ByteArray(4).also { DataInputStream(s).readFully(it) } }
        if (String(magic) == "ZDT3") {
            unpackXz(c, key, fd, onProgress)
            return keep
        }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
        val slots = java.util.concurrent.Semaphore(threads * 2)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val written = java.util.concurrent.atomic.AtomicLong()
        FileOutputStream(fd).use { fo ->
            val ch = fo.channel
            c.assets.open("libmgrpc.zdat").use { raw ->
                val input = DataInputStream(raw.buffered(512 * 1024))
                val header = ByteArray(24).also { input.readFully(it) }
                val hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                if (hb.getInt(0) != 0x3254445A) throw PcException("libmgrpc.zdat: formato")
                val chunk = hb.getInt(4)
                val size = hb.getLong(8)
                val spec = SecretKeySpec(key, "AES")
                var done = 0L
                var i = 0
                while (done < size && failure.get() == null) {
                    val n = minOf(chunk.toLong(), size - done).toInt()
                    val blockLen = Integer.reverseBytes(input.readInt())
                    if (blockLen < 16 || blockLen > chunk + chunk / 8 + 1024 + 16) throw PcException("libmgrpc.zdat: bloco $i")
                    slots.acquire()
                    val block = ByteArray(blockLen).also { input.readFully(it) }
                    val index = i
                    val offset = done
                    pool.execute {
                        val inflater = java.util.zip.Inflater()
                        try {
                            val nonce = ByteArray(12)
                            System.arraycopy(header, 16, nonce, 0, 8)
                            ByteBuffer.wrap(nonce, 8, 4).order(ByteOrder.BIG_ENDIAN).putInt(index)
                            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                            cipher.init(Cipher.DECRYPT_MODE, spec, GCMParameterSpec(128, nonce))
                            cipher.updateAAD(header)
                            val dec = cipher.doFinal(block)
                            val plain = ByteArray(n)
                            inflater.setInput(dec)
                            var got = 0
                            while (got < n && !inflater.finished()) {
                                val k = inflater.inflate(plain, got, n - got)
                                if (k == 0 && inflater.needsInput()) break
                                got += k
                            }
                            if (got != n) throw PcException("libmgrpc.zdat: pedaco $index")
                            val bb = ByteBuffer.wrap(plain)
                            var at = offset
                            while (bb.hasRemaining()) at += ch.write(bb, at)
                            onProgress(written.addAndGet(n.toLong()), size)
                        } catch (t: Throwable) {
                            failure.compareAndSet(null, t)
                        } finally {
                            inflater.end()
                            slots.release()
                        }
                    }
                    done += n
                    i++
                }
                pool.shutdown()
                pool.awaitTermination(5, java.util.concurrent.TimeUnit.MINUTES)
                failure.get()?.let { throw PcException("libmgrpc.zdat: ${it.message}") }
                if (written.get() != size) throw PcException("libmgrpc.zdat: ${written.get()} de $size bytes")
            }
        }
        return keep
    }

    private fun unpackXz(c: Context, key: ByteArray, fd: java.io.FileDescriptor, onProgress: (Long, Long) -> Unit) {
        val threads = 2
        val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
        val slots = java.util.concurrent.Semaphore(threads)
        val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
        val written = java.util.concurrent.atomic.AtomicLong()
        FileOutputStream(fd).use { fo ->
            val ch = fo.channel
            c.assets.open("libmgrpc.zdat").use { raw ->
                val input = DataInputStream(raw.buffered(256 * 1024))
                val header = ByteArray(24).also { input.readFully(it) }
                val hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val chunk = hb.getInt(4)
                val size = hb.getLong(8)
                val spec = SecretKeySpec(key, "AES")
                var done = 0L
                var i = 0
                while (done < size && failure.get() == null) {
                    val n = minOf(chunk.toLong(), size - done).toInt()
                    val blockLen = Integer.reverseBytes(input.readInt())
                    if (blockLen < 16 || blockLen > chunk + (chunk shr 3) + 65536) throw PcException("libmgrpc.zdat: bloco $i")
                    slots.acquire()
                    val block = ByteArray(blockLen).also { input.readFully(it) }
                    val index = i
                    val offset = done
                    pool.execute {
                        try {
                            val nonce = ByteArray(12)
                            System.arraycopy(header, 16, nonce, 0, 8)
                            ByteBuffer.wrap(nonce, 8, 4).order(ByteOrder.BIG_ENDIAN).putInt(index)
                            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                            cipher.init(Cipher.DECRYPT_MODE, spec, GCMParameterSpec(128, nonce))
                            cipher.updateAAD(header)
                            val dec = cipher.doFinal(block)
                            val buf = ByteArray(256 * 1024)
                            var at = offset
                            var rem = n
                            org.tukaani.xz.XZInputStream(java.io.ByteArrayInputStream(dec)).use { xz ->
                                while (rem > 0) {
                                    val k = xz.read(buf, 0, minOf(buf.size, rem))
                                    if (k <= 0) break
                                    val bb = ByteBuffer.wrap(buf, 0, k)
                                    while (bb.hasRemaining()) at += ch.write(bb, at)
                                    rem -= k
                                }
                            }
                            if (rem != 0) throw PcException("libmgrpc.zdat: bloco $index truncado ($rem)")
                            onProgress(written.addAndGet(n.toLong()), size)
                        } catch (t: Throwable) {
                            failure.compareAndSet(null, t)
                        } finally {
                            slots.release()
                        }
                    }
                    done += n
                    i++
                }
                pool.shutdown()
                pool.awaitTermination(10, java.util.concurrent.TimeUnit.MINUTES)
                failure.get()?.let { throw PcException("libmgrpc.zdat: ${it.message}") }
                if (written.get() != size) throw PcException("libmgrpc.zdat: ${written.get()} de $size bytes")
            }
        }
    }
}
