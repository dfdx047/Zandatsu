// SPDX-License-Identifier: GPL-3.0-only
// Copyright (c) 2026 DFD (dfdx047)
// Additional terms under GPLv3 Section 7(b) apply to DFD (dfdx047) contributions; see NOTICE.

package com.dfdx047.zandatsu.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipInputStream

/**
 * DLC do Xbox 360 importados pelo jogador. Os pacotes (STFS "LIVE"/"PIRS"/"CON ") ficam em <appDir>/dlc/.
 * No arranque do jogo, src/mgr_dlc.cpp extrai cada pacote novo via ContentManager do SDK para
 * mgr/0000000000000000/4B4E080A/00000002/<nome>/ e deixa a marca "<nome>.instalado".
 *
 * v1.5:
 * - Suporta importar pacotes STFS diretamente OU arquivos .zip contendo um ou mais pacotes STFS
 *   (ex.: "Blade Wolf (World) (Addon).zip", "Jetstream (World) (Addon).zip").
 * - Classifica trajes ativos no Xbox 360 TU0 (data101..105) vs expansoes de historia/VR (data106..108)
 *   que exigem Title Update no 360 (e ja estao 100% inclusas na versao de PC).
 */
object DlcFiles {
    const val TITLE_ID = "4B4E080A"

    /** [damaged]: o jogo nao conseguiu instalar o pacote; [needsTitleUpdate]: Sam/Wolf/VR exigem TU no 360 base. */
    data class Package(
        val file: String,
        val name: String,
        val bytes: Long,
        val installed: Boolean,
        val damaged: Boolean = false,
        val needsTitleUpdate: Boolean = false,
    )

    val dir: File get() = File(AppPaths.appDir, "dlc")
    private val installRoot: File get() = File(AppPaths.appDir, "mgr/0000000000000000/$TITLE_ID/00000002")

    private fun isStoryOrVrExpansion(name: String, file: String): Boolean {
        val low = (name + " " + file).lowercase()
        return low.contains("sam's side") || low.contains("jetstream") ||
            low.contains("wolf's side") || low.contains("blade wolf") ||
            low.contains("vr mission") ||
            file.equals("AB802768E356039740912D97107D7ACE9275CE9D4B", ignoreCase = true) ||
            file.equals("4C526F5275130ABB7264B6E8FDFD1AC461C2EBFC4B", ignoreCase = true) ||
            file.equals("E15C14A1D639CC6A2D35F417A8CE3F76940A130E4B", ignoreCase = true)
    }

    fun list(): List<Package> = (dir.listFiles() ?: emptyArray())
        .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(INSTALLING) }
        .map { f ->
            if (f.name.endsWith(DAMAGED)) {
                val file = f.name.removeSuffix(DAMAGED)
                val name = runCatching { f.readText().trim() }.getOrNull().orEmpty().ifEmpty { file }
                Package(file, name, 0, installed = false, damaged = true, needsTitleUpdate = isStoryOrVrExpansion(name, file))
            } else if (f.name.endsWith(MARKER)) {
                val file = f.name.removeSuffix(MARKER)
                val name = runCatching { f.readText().trim() }.getOrNull().orEmpty().ifEmpty { file }
                val size = File(installRoot, file).walkBottomUp().filter { it.isFile }.sumOf { it.length() }
                Package(file, name, size, installed = true, damaged = false, needsTitleUpdate = isStoryOrVrExpansion(name, file))
            } else {
                val name = displayName(f) ?: f.name
                Package(
                    f.name,
                    name,
                    f.length(),
                    installed = File(dir, f.name + MARKER).isFile,
                    damaged = false,
                    needsTitleUpdate = isStoryOrVrExpansion(name, f.name),
                )
            }
        }
        .distinctBy { it.file }
        .sortedBy { it.name.lowercase() }

    /** O nome do pacote no cabecalho STFS (0x411, UTF-16 big-endian), ou null se nao for um pacote do 360. */
    fun displayName(file: File): String? = try {
        RandomAccessFile(file, "r").use { f ->
            val head = ByteArray(0x500)
            f.readFully(head)
            if (!isPackage(head)) return null
            String(head, 0x411, 0x80, Charsets.UTF_16BE).substringBefore('\u0000').trim().ifEmpty { null }
        }
    } catch (_: Exception) {
        null
    }

    private fun isPackage(head: ByteArray): Boolean {
        if (head.size < 4) return false
        val magic = String(head, 0, 4, Charsets.US_ASCII)
        return magic == "LIVE" || magic == "PIRS" || magic == "CON "
    }

    private fun isZip(head: ByteArray): Boolean =
        head.size >= 4 && head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
            head[2] == 0x03.toByte() && head[3] == 0x04.toByte()

    class NotAPackage(val fileName: String) : Exception(fileName)

    /**
     * Importa um pacote STFS direto ou um .zip contendo pacotes STFS.
     * Devolve a lista de pacotes importados (lanca [NotAPackage] se nao houver nenhum pacote LIVE/PIRS/CON).
     */
    fun importAll(context: Context, uri: Uri, progress: (done: Long, total: Long, name: String) -> Unit): List<Package> {
        val resolver = context.contentResolver
        var name = "dlc_${System.currentTimeMillis()}"
        var total = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) total = c.getLong(1)
            }
        }
        name = name.replace('/', '_')
        dir.mkdirs()

        // Le os 4 primeiros bytes para detectar STFS direto vs ZIP
        val head = ByteArray(4)
        val got = resolver.openInputStream(uri)?.use { input ->
            var n = 0
            while (n < 4) {
                val r = input.read(head, n, 4 - n)
                if (r < 0) break
                n += r
            }
            n
        } ?: throw NotAPackage(name)

        if (got < 4) throw NotAPackage(name)

        if (isZip(head)) {
            return importFromZip(context, uri, name, total, progress)
        }
        if (!isPackage(head)) throw NotAPackage(name)

        val tmp = File(dir, "$name.part")
        resolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(1 shl 20)
                var done = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    progress(done, total, name)
                }
            }
        } ?: throw NotAPackage(name)
        return listOf(finalizeImportedFile(tmp, name))
    }

    /** Compatibilidade com chamadas existentes que importam 1 URI. */
    fun import(context: Context, uri: Uri, progress: (done: Long, total: Long, name: String) -> Unit): Package =
        importAll(context, uri, progress).first()

    private fun importFromZip(
        context: Context,
        uri: Uri,
        zipName: String,
        zipTotal: Long,
        progress: (done: Long, total: Long, name: String) -> Unit,
    ): List<Package> {
        val imported = ArrayList<Package>()
        val buf = ByteArray(1 shl 20)
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw.buffered(256 * 1024)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    val entryName = entry.name.substringAfterLast('/').substringAfterLast('\\').ifBlank { "dlc_${imported.size}" }
                    val hdr = ByteArray(4)
                    var got = 0
                    while (got < 4) {
                        val r = zis.read(hdr, got, 4 - got)
                        if (r < 0) break
                        got += r
                    }
                    if (got == 4 && isPackage(hdr)) {
                        val tmp = File(dir, "$entryName.part")
                        var done = 4L
                        val entryTotal = if (entry.size > 0) entry.size else zipTotal
                        tmp.outputStream().use { out ->
                            out.write(hdr)
                            while (true) {
                                val n = zis.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                progress(done, entryTotal, entryName)
                            }
                        }
                        imported += finalizeImportedFile(tmp, entryName)
                    }
                    zis.closeEntry()
                }
            }
        }
        if (imported.isEmpty()) throw NotAPackage(zipName)
        return imported
    }

    private fun finalizeImportedFile(tmp: File, name: String): Package {
        val dest = File(dir, name)
        dest.delete()
        File(dir, name + MARKER).delete()
        File(dir, name + DAMAGED).delete()
        File(dir, name + INSTALLING).delete()
        File(installRoot, name).deleteRecursively()
        tmp.renameTo(dest)
        val disp = displayName(dest) ?: name
        return Package(name, disp, dest.length(), installed = false, damaged = false, needsTitleUpdate = isStoryOrVrExpansion(disp, name))
    }

    /** Remove o pacote, a marca e o que foi instalado dele. */
    fun remove(file: String) {
        File(dir, file).delete()
        File(dir, file + MARKER).delete()
        File(dir, file + DAMAGED).delete()
        File(dir, file + INSTALLING).delete()
        File(installRoot, file).deleteRecursively()
        File(installRoot.parentFile, "Headers/00000002/$file.header").delete()
    }

    private const val MARKER = ".instalado"
    private const val DAMAGED = ".danificado"
    private const val INSTALLING = ".a_instalar"
}
