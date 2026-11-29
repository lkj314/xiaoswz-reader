package com.xiaoswz.reader.data.localbook

import android.content.Context
import android.net.Uri
import com.xiaoswz.reader.data.model.BookDetailDto
import com.xiaoswz.reader.data.model.ChapterContentDto
import com.xiaoswz.reader.data.model.ChapterDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.UUID

/**
 * 本地 txt 书库（0.20.6）：
 * 导入 → 编码探测 → 分章 → 落盘 → 入书架。
 *
 * 与主站书源的关系：**不替代、不混入**。本地书 slug 以 `lb_` 开头，
 * 章节 id 形如 `lb:<bookId>:<index>`；BookRepository 在最前面拦一道，
 * 命中本地就走文件，不触网。这样阅读器/目录/标注等全部既有逻辑零改动可用。
 */
object LocalBookStore {
    private const val DIR = "local_books"
    private const val PREFIX_BOOK = "lb_"
    private const val PREFIX_CHAPTER = "lb:"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Serializable
    data class LocalBookMeta(
        val id: String,
        val title: String,
        val author: String? = null,
        val chapterCount: Int = 0,
        val importedAt: Long = 0L,
        val charCount: Int = 0,
    )

    @Serializable
    private data class ChapterMeta(val index: Int, val title: String)

    fun isLocalBook(slug: String) = slug.startsWith(PREFIX_BOOK)

    fun isLocalChapter(chapterId: String) = chapterId.startsWith(PREFIX_CHAPTER)

    private fun root(context: Context): File =
        File(context.filesDir, DIR).apply { mkdirs() }

    private fun bookDir(context: Context, bookId: String): File =
        File(root(context), bookId).apply { mkdirs() }

    /**
     * 由 SAF 的 Uri 导入本地书籍（0.21.0 起支持 TXT + EPUB）。
     * 类型判定：扩展名 .epub 或文件头是 ZIP 魔数 `PK\x03\x04`；否则按纯文本处理。
     *
     * @return 新书的 bookId
     */
    suspend fun importFile(
        context: Context,
        uri: Uri,
        fallbackName: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("无法读取文件")
            if (bytes.isEmpty()) error("文件为空")
            val name = fallbackName ?: queryDisplayName(context, uri)
            val baseName = (name ?: "本地书籍").substringBeforeLast('.').ifBlank { "本地书籍" }

            if (looksLikeEpub(name, bytes)) {
                val book = EpubParser.parse(bytes)
                persist(
                    context = context,
                    title = book.title?.takeIf { it.isNotBlank() } ?: baseName,
                    author = book.author?.takeIf { it.isNotBlank() },
                    chapters = book.chapters.map { it.title to it.text },
                )
            } else {
                val text = decodeText(bytes)
                val (titles, bodies) = splitChapters(text)
                if (bodies.isEmpty()) error("没有解析到正文")
                persist(context, baseName, null, titles.zip(bodies))
            }
        }
    }

    /** 兼容 0.20.6 的旧调用点（TXT 专用入口，行为等同 importFile） */
    suspend fun importTxt(
        context: Context,
        uri: Uri,
        fallbackName: String? = null,
    ): Result<String> = importFile(context, uri, fallbackName)

    /** 落盘：章节正文 + 章节表 + 元信息。TXT 与 EPUB 共用同一条写入路径。 */
    private fun persist(
        context: Context,
        title: String,
        author: String?,
        chapters: List<Pair<String, String>>,
    ): String {
        val bookId = PREFIX_BOOK + UUID.randomUUID().toString().take(8)
        val dir = bookDir(context, bookId)
        var chars = 0
        chapters.forEachIndexed { i, (_, body) ->
            File(dir, "c_$i.txt").writeText(body)
            chars += body.length
        }
        val metas = chapters.mapIndexed { i, (chapterTitle, _) -> ChapterMeta(i, chapterTitle) }
        File(dir, "chapters.json").writeText(
            json.encodeToString(ListSerializer(ChapterMeta.serializer()), metas),
        )
        File(dir, "meta.json").writeText(
            json.encodeToString(
                LocalBookMeta.serializer(),
                LocalBookMeta(
                    id = bookId,
                    title = title,
                    author = author,
                    chapterCount = chapters.size,
                    importedAt = System.currentTimeMillis(),
                    charCount = chars,
                ),
            ),
        )
        return bookId
    }

    private fun looksLikeEpub(name: String?, bytes: ByteArray): Boolean {
        if (name?.endsWith(".epub", ignoreCase = true) == true) return true
        return bytes.size > 4 &&
            bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()
    }

    fun getMeta(context: Context, bookId: String): LocalBookMeta? {
        val f = File(bookDir(context, bookId), "meta.json")
        if (!f.exists()) return null
        return runCatching {
            json.decodeFromString(LocalBookMeta.serializer(), f.readText())
        }.getOrNull()
    }

    fun listAll(context: Context): List<LocalBookMeta> =
        root(context).listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { getMeta(context, it.name) }
            ?.sortedByDescending { it.importedAt }
            ?: emptyList()

    /** 目录：转成与主站一致的 BookDetailDto，供阅读器直接复用 */
    fun getDetail(context: Context, bookId: String): BookDetailDto? {
        val meta = getMeta(context, bookId) ?: return null
        val chapters = readChapterMetas(context, bookId).map { m ->
            ChapterDto(
                id = "$PREFIX_CHAPTER$bookId:${m.index}",
                name = m.title,
                index = m.index,
            )
        }
        return BookDetailDto(
            id = bookId,
            name = meta.title,
            author = meta.author,
            chapterCount = meta.chapterCount,
            chapters = chapters,
        )
    }

    fun getChapter(context: Context, chapterId: String): ChapterContentDto? {
        val parts = chapterId.removePrefix(PREFIX_CHAPTER).split(":")
        if (parts.size != 2) return null
        val bookId = parts[0]
        val index = parts[1].toIntOrNull() ?: return null
        val meta = getMeta(context, bookId) ?: return null
        val title = readChapterMetas(context, bookId)
            .firstOrNull { it.index == index }?.title
            ?: "第${index + 1}章"
        val body = File(bookDir(context, bookId), "c_$index.txt")
            .takeIf { it.exists() }
            ?.readText()
            ?: return null
        return ChapterContentDto(
            id = chapterId,
            title = title,
            content = body,
            bookName = meta.title,
            bookSlug = bookId,
        )
    }

    fun delete(context: Context, bookId: String): Boolean =
        bookDir(context, bookId).deleteRecursively()

    // ── 内部 ──

    private fun readChapterMetas(context: Context, bookId: String): List<ChapterMeta> {
        val f = File(bookDir(context, bookId), "chapters.json")
        if (!f.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ChapterMeta.serializer()), f.readText())
        }.getOrDefault(emptyList())
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()

    /**
     * 编码探测顺序：BOM → UTF-8 严格校验 → GBK → Latin-1 兜底。
     * 中文 txt 大量是 GBK，直接按 UTF-8 读会整篇乱码，所以必须严格校验而不是 replace。
     */
    internal fun decodeText(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        val strictUtf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
        if (strictUtf8 != null) return strictUtf8
        return runCatching { String(bytes, Charset.forName("GBK")) }
            .getOrElse { String(bytes, Charsets.ISO_8859_1) }
    }

    private val chapterPattern = Regex(
        "^[\\s\\u3000]*(第[零一二三四五六七八九十百千万两0-9０-９]{1,10}[章节回卷][^\\n]{0,40}" +
            "|序章[^\\n]{0,30}|楔子[^\\n]{0,30}|番外[^\\n]{0,30}|尾声[^\\n]{0,30})$",
        RegexOption.MULTILINE,
    )

    /**
     * 分章：命中标题行即切；命中不足 2 次则按约 4000 字均匀切块。
     * @return (章节标题列表, 章节正文列表)
     */
    internal fun splitChapters(text: String): Pair<List<String>, List<String>> {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val matches = chapterPattern.findAll(normalized).toList()
        if (matches.size >= 2) {
            val titles = mutableListOf<String>()
            val bodies = mutableListOf<String>()
            // 第一个标题之前的内容作为「前言」
            val preface = normalized.substring(0, matches.first().range.first).trim()
            if (preface.length > 40) {
                titles.add("前言")
                bodies.add(preface)
            }
            matches.forEachIndexed { i, m ->
                val start = m.range.last + 1
                val end = if (i + 1 < matches.size) matches[i + 1].range.first else normalized.length
                val title = m.value.trim().replace(Regex("\\s+"), " ")
                val body = normalized.substring(start, end).trim()
                if (body.isNotBlank()) {
                    titles.add(title)
                    bodies.add(body)
                }
            }
            if (bodies.size >= 2) return titles to bodies
        }

        // 无章节标记：按 4000 字切块
        val clean = normalized.trim()
        if (clean.isBlank()) return emptyList<String>() to emptyList()
        val chunk = 4000
        val titles = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        var cursor = 0
        var index = 1
        while (cursor < clean.length) {
            val end = minOf(cursor + chunk, clean.length)
            titles.add("第${index}节")
            bodies.add(clean.substring(cursor, end).trim())
            cursor = end
            index++
        }
        return titles to bodies
    }
}
