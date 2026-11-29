package com.xiaoswz.reader.data.backup

import android.content.Context
import android.net.Uri
import com.xiaoswz.reader.data.annotation.AnnotationRepository
import com.xiaoswz.reader.data.bookshelf.BookEntity
import com.xiaoswz.reader.data.bookshelf.BookshelfRepository
import com.xiaoswz.reader.data.settings.ReaderSettings
import com.xiaoswz.reader.data.settings.ReaderSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 本地备份与恢复（0.20.6）。
 *
 * 内容：书架（含进度/状态）+ 全部标注（高亮/书签/备注）+ 阅读设置。
 * 不含正文缓存（体积大且可重下）、不含账号凭证。
 *
 * 为什么需要：云同步要求登录，游客换机等于数据全丢；标注是用户创作，丢了找不回。
 */
object BackupManager {
    private const val BOOKS_ENTRY = "bookshelf.json"
    private const val SETTINGS_ENTRY = "reader_settings.json"
    private const val ANNO_PREFIX = "annotations/"

    data class Summary(val books: Int, val annotations: Int)

    suspend fun export(context: Context, uri: Uri): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            val books = BookshelfRepository(context.applicationContext).observeAll().first()
            val settings = ReaderSettingsRepository(context.applicationContext).settingsFlow.first()
            val annoDir = File(context.filesDir, "annotations")
            val annoFiles = annoDir.listFiles()?.filter { it.isFile && it.extension == "json" }.orEmpty()

            val out = context.contentResolver.openOutputStream(uri)
                ?: error("无法写入目标文件")
            ZipOutputStream(out.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(BOOKS_ENTRY))
                zip.write(booksToJson(books).toByteArray())
                zip.closeEntry()

                zip.putNextEntry(ZipEntry(SETTINGS_ENTRY))
                zip.write(settingsToJson(settings).toByteArray())
                zip.closeEntry()

                annoFiles.forEach { f ->
                    zip.putNextEntry(ZipEntry(ANNO_PREFIX + f.name))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            Summary(books = books.size, annotations = annoFiles.size)
        }
    }

    suspend fun import(context: Context, uri: Uri): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            var books = 0
            var annos = 0
            val shelf = BookshelfRepository(context.applicationContext)
            var pendingSettings: ReaderSettings? = null

            val input = context.contentResolver.openInputStream(uri) ?: error("无法读取备份文件")
            ZipInputStream(input.buffered()).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory) {
                        when {
                            name == BOOKS_ENTRY -> {
                                val text = zip.readBytes().toString(Charsets.UTF_8)
                                books = importBooks(text, shelf)
                            }
                            name == SETTINGS_ENTRY -> {
                                val text = zip.readBytes().toString(Charsets.UTF_8)
                                pendingSettings = parseSettings(text)
                            }
                            name.startsWith(ANNO_PREFIX) && name.endsWith(".json") -> {
                                val fileName = name.removePrefix(ANNO_PREFIX)
                                // 防路径穿越：只允许纯文件名（0.21.1 抽成纯函数并加单测）
                                if (isSafeEntryName(fileName)) {
                                    val dir = File(context.filesDir, "annotations").apply { mkdirs() }
                                    File(dir, fileName).writeBytes(zip.readBytes())
                                    annos++
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            pendingSettings?.let { s ->
                ReaderSettingsRepository(context.applicationContext).update { s }
            }
            Summary(books = books, annotations = annos)
        }
    }

    private suspend fun importBooks(text: String, shelf: BookshelfRepository): Int {
        val arr = JSONArray(text)
        var count = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val slug = o.optString("slug")
            if (slug.isBlank()) continue
            runCatching {
                shelf.add(
                    BookEntity(
                        slug = slug,
                        title = o.optString("title", slug),
                        author = o.optString("author").ifBlank { null },
                        coverUrl = o.optString("coverUrl").ifBlank { null },
                        firstChapterId = o.optString("firstChapterId").ifBlank { null },
                        lastChapterId = o.optString("lastChapterId").ifBlank { null },
                        lastChapterTitle = o.optString("lastChapterTitle").ifBlank { null },
                        status = o.optString("status", "reading"),
                        progressPercent = o.optInt("progressPercent", 0),
                        addedAt = o.optLong("addedAt", System.currentTimeMillis()),
                        lastReadAt = o.optLong("lastReadAt", 0L),
                    ),
                )
                count++
            }
        }
        return count
    }

    private fun booksToJson(books: List<BookEntity>): String {
        val arr = JSONArray()
        books.forEach { b ->
            arr.put(
                JSONObject().apply {
                    put("slug", b.slug)
                    put("title", b.title)
                    put("author", b.author ?: "")
                    put("coverUrl", b.coverUrl ?: "")
                    put("firstChapterId", b.firstChapterId ?: "")
                    put("lastChapterId", b.lastChapterId ?: "")
                    put("lastChapterTitle", b.lastChapterTitle ?: "")
                    put("status", b.status)
                    put("progressPercent", b.progressPercent)
                    put("addedAt", b.addedAt)
                    put("lastReadAt", b.lastReadAt)
                },
            )
        }
        return arr.toString()
    }

    private fun settingsToJson(s: ReaderSettings): String = JSONObject().apply {
        put("fontSize", s.fontSize)
        put("themeIndex", s.themeIndex)
        put("pageMode", s.pageMode)
        put("lineSpacing", s.lineSpacing.toDouble())
        put("paraSpacing", s.paraSpacing)
        put("marginIndex", s.marginIndex)
        put("indentFirstLine", s.indentFirstLine)
        put("volumeKeyPaging", s.volumeKeyPaging)
        put("keepScreenOn", s.keepScreenOn)
        put("prefetchNext", s.prefetchNext)
        put("prefetchPrev", s.prefetchPrev)
        put("continuousScroll", s.continuousScroll)
        put("prefetchWifiOnly", s.prefetchWifiOnly)
        put("ttsRate", s.ttsRate.toDouble())
        put("ttsSleepMinutes", s.ttsSleepMinutes)
        put("ttsRange", s.ttsRange)
        put("blueLightFilter", s.blueLightFilter)
        put("brightness", s.brightness.toDouble())
        put("warmth", s.warmth.toDouble())
        put("traditionalChinese", s.traditionalChinese)
        put("autoScrollSpeed", s.autoScrollSpeed)
        put("pageAnimation", s.pageAnimation)
        put("restReminderEnabled", s.restReminderEnabled)
        put("restReminderMinutes", s.restReminderMinutes)
    }.toString()

    private fun parseSettings(text: String): ReaderSettings {
        val o = JSONObject(text)
        val d = ReaderSettings()
        return ReaderSettings(
            fontSize = o.optInt("fontSize", d.fontSize),
            themeIndex = o.optInt("themeIndex", d.themeIndex),
            pageMode = o.optInt("pageMode", d.pageMode),
            lineSpacing = o.optDouble("lineSpacing", d.lineSpacing.toDouble()).toFloat(),
            paraSpacing = o.optInt("paraSpacing", d.paraSpacing),
            marginIndex = o.optInt("marginIndex", d.marginIndex),
            indentFirstLine = o.optBoolean("indentFirstLine", d.indentFirstLine),
            volumeKeyPaging = o.optBoolean("volumeKeyPaging", d.volumeKeyPaging),
            keepScreenOn = o.optBoolean("keepScreenOn", d.keepScreenOn),
            updateServerUrl = d.updateServerUrl,
            prefetchNext = o.optInt("prefetchNext", d.prefetchNext),
            prefetchPrev = o.optInt("prefetchPrev", d.prefetchPrev),
            continuousScroll = o.optBoolean("continuousScroll", d.continuousScroll),
            prefetchWifiOnly = o.optBoolean("prefetchWifiOnly", d.prefetchWifiOnly),
            ttsRate = o.optDouble("ttsRate", d.ttsRate.toDouble()).toFloat(),
            ttsSleepMinutes = o.optInt("ttsSleepMinutes", d.ttsSleepMinutes),
            ttsRange = o.optInt("ttsRange", d.ttsRange),
            blueLightFilter = o.optBoolean("blueLightFilter", d.blueLightFilter),
            brightness = o.optDouble("brightness", d.brightness.toDouble()).toFloat(),
            warmth = o.optDouble("warmth", d.warmth.toDouble()).toFloat(),
            traditionalChinese = o.optBoolean("traditionalChinese", d.traditionalChinese),
            autoScrollSpeed = o.optInt("autoScrollSpeed", d.autoScrollSpeed),
            pageAnimation = o.optInt("pageAnimation", d.pageAnimation),
            restReminderEnabled = o.optBoolean("restReminderEnabled", d.restReminderEnabled),
            restReminderMinutes = o.optInt("restReminderMinutes", d.restReminderMinutes),
        )
    }
}

/**
 * 备份条目名安全校验（0.21.1 抽成纯函数）。
 *
 * 恢复备份时 zip 里的条目名完全由文件提供，`annotations/../../databases/x` 这类名字
 * 一旦被直接拼进 filesDir 就会写到应用私有目录之外（Zip Slip）。
 * 规则：必须是**纯文件名**——不含路径分隔符、不含 `..`、非空。
 */
internal fun isSafeEntryName(fileName: String): Boolean {
    if (fileName.isEmpty()) return false
    if (fileName.contains('/') || fileName.contains('\\')) return false
    if (fileName.contains("..")) return false
    return fileName != "." && fileName != ".."
}
