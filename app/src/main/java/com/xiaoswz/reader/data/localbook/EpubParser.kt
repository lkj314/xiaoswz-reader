package com.xiaoswz.reader.data.localbook

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * EPUB 解析器（0.21.0）。
 *
 * 设计约束：**只依赖 JVM 标准库**（java.util.zip + javax.xml DOM），不碰任何 Android API。
 * 这样它可以被普通 JUnit 用例直接覆盖——本地书导入这条链路最容易在改编码/分章时悄悄坏掉，
 * 而它偏偏是「没有 UI 就看不见」的逻辑。
 *
 * 支持的 EPUB 形态：EPUB 2 / EPUB 3（container.xml → OPF → spine），
 * 章节正文从 XHTML 抽成纯文本；nav / toc 文档会被跳过，避免目录页混进正文。
 *
 * 不支持（有意为之，避免把包体做大）：DRM、固定版式（fixed-layout）、内嵌图片渲染。
 * 图片在纯文本阅读器里没有落点，直接丢弃比塞占位符更干净。
 */
object EpubParser {

    data class Chapter(val title: String, val text: String)

    data class Book(
        val title: String?,
        val author: String?,
        val chapters: List<Chapter>,
    )

    /** 单条目上限，防 zip 炸弹把手机内存吃穿 */
    private const val MAX_ENTRY_BYTES = 40L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 160L * 1024 * 1024
    private const val MAX_CHAPTERS = 3000

    /**
     * @throws IllegalStateException 结构不合法 / 没有正文
     */
    fun parse(bytes: ByteArray): Book {
        require(bytes.size > 4) { "文件过小，不是有效的 EPUB" }
        val entries = readEntries(bytes)
        if (entries.isEmpty()) error("EPUB 压缩包为空")

        val opfPath = findOpfPath(entries) ?: error("EPUB 缺少 OPF 清单，无法解析")
        val opfBytes = entries[opfPath]
            ?: entries.entries.firstOrNull { it.key.equals(opfPath, ignoreCase = true) }?.value
            ?: error("EPUB 清单文件缺失：$opfPath")

        val opf = parseXml(opfBytes) ?: error("EPUB 清单不是合法 XML")
        val opfDir = opfPath.substringBeforeLast('/', "")

        val title = firstText(opf, "title")
        val author = firstText(opf, "creator")

        val manifest = HashMap<String, ManifestItem>()
        val itemNodes = opf.getElementsByTagName("*")
        for (i in 0 until itemNodes.length) {
            val el = itemNodes.item(i) as? Element ?: continue
            if (!el.localName.equals("item", true)) continue
            val id = el.getAttribute("id").orEmpty()
            val href = el.getAttribute("href").orEmpty()
            if (id.isEmpty() || href.isEmpty()) continue
            manifest[id] = ManifestItem(
                href = href,
                mediaType = el.getAttribute("media-type").orEmpty(),
                properties = el.getAttribute("properties").orEmpty(),
            )
        }

        val spineRefs = mutableListOf<String>()
        val allNodes = opf.getElementsByTagName("*")
        for (i in 0 until allNodes.length) {
            val el = allNodes.item(i) as? Element ?: continue
            if (!el.localName.equals("itemref", true)) continue
            val idref = el.getAttribute("idref").orEmpty()
            if (idref.isNotEmpty()) spineRefs.add(idref)
        }
        if (spineRefs.isEmpty()) error("EPUB 清单里没有 spine，无法确定阅读顺序")

        val chapters = mutableListOf<Chapter>()
        spineRefs.forEachIndexed { order, idref ->
            if (chapters.size >= MAX_CHAPTERS) return@forEachIndexed
            val item = manifest[idref] ?: return@forEachIndexed
            val props = item.properties.lowercase()
            // 目录页（nav）不是正文，混进来会出现一整章全是链接
            if (props.contains("nav")) return@forEachIndexed
            if (item.mediaType.isNotEmpty() &&
                !item.mediaType.contains("html", true) &&
                !item.mediaType.contains("xml", true)
            ) {
                return@forEachIndexed
            }

            val path = resolvePath(opfDir, item.href)
            val raw = lookup(entries, path) ?: return@forEachIndexed
            val html = decodeHtml(raw)
            if (html.isBlank()) return@forEachIndexed
            val text = htmlToText(html)
            if (text.length < 5) return@forEachIndexed

            val fallback = "第${chapters.size + 1}章"
            val heading = extractHeading(html) ?: fallback
            chapters.add(Chapter(title = cleanTitle(heading, order + 1), text = text))
        }

        if (chapters.isEmpty()) error("EPUB 里没有可阅读的正文")
        return Book(title = title, author = author, chapters = chapters)
    }

    // ── zip ──

    private data class ManifestItem(val href: String, val mediaType: String, val properties: String)

    private fun readEntries(bytes: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var entrySize = 0L
                while (true) {
                    val n = zip.read(chunk)
                    if (n <= 0) break
                    entrySize += n
                    if (entrySize > MAX_ENTRY_BYTES) break
                    buf.write(chunk, 0, n)
                }
                total += entrySize
                if (total > MAX_TOTAL_BYTES) error("EPUB 解压后体积过大")
                if (entrySize > 0) out[entry.name] = buf.toByteArray()
            }
        }
        return out
    }

    /** 优先读 container.xml；缺失时退化为「找第一个 .opf」 */
    private fun findOpfPath(entries: Map<String, ByteArray>): String? {
        val container = entries.entries.firstOrNull {
            it.key.equals("META-INF/container.xml", true)
        }?.value
        if (container != null) {
            parseXml(container)?.let { doc ->
                val nodes = doc.getElementsByTagName("*")
                for (i in 0 until nodes.length) {
                    val el = nodes.item(i) as? Element ?: continue
                    if (!el.localName.equals("rootfile", true)) continue
                    val fullPath = el.getAttribute("full-path").orEmpty()
                    if (fullPath.isNotEmpty()) return fullPath
                }
            }
        }
        return entries.keys.firstOrNull { it.endsWith(".opf", true) }
    }

    private fun lookup(entries: Map<String, ByteArray>, path: String): ByteArray? {
        entries[path]?.let { return it }
        val decoded = percentDecode(path)
        entries[decoded]?.let { return it }
        return entries.entries.firstOrNull { it.key.equals(decoded, true) }?.value
    }

    private fun resolvePath(baseDir: String, href: String): String {
        val target = percentDecode(href.substringBefore('#').substringBefore('?'))
        val segments = ArrayList<String>()
        if (baseDir.isNotEmpty()) baseDir.split('/').forEach { if (it.isNotEmpty()) segments.add(it) }
        target.split('/').forEach { seg ->
            when (seg) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.size - 1)
                else -> segments.add(seg)
            }
        }
        return segments.joinToString("/")
    }

    private fun percentDecode(s: String): String {
        if (!s.contains('%')) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) {
                val hex = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    sb.append(hex.toChar())
                    i += 3
                    continue
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    // ── xml ──

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document? = runCatching {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        // 关闭外部实体，避免 XXE；部分低版本实现不支持这些特性，失败就跳过
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }.getOrNull()

    private fun firstText(doc: org.w3c.dom.Document, localName: String): String? {
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (!el.localName.equals(localName, true)) continue
            val text = el.textContent?.trim().orEmpty()
            if (text.isNotEmpty()) return text
        }
        return null
    }

    // ── html → text ──

    private fun decodeHtml(bytes: ByteArray): String {
        val head = String(bytes, 0, minOf(bytes.size, 1024), Charsets.ISO_8859_1)
        val declared = Regex("(?i)charset\\s*=\\s*[\"']?([\\w-]+)")
            .find(head)?.groupValues?.get(1)
        if (declared != null) {
            val cs = runCatching { charset(declared) }.getOrNull()
            if (cs != null) return String(bytes, cs)
        }
        return runCatching { LocalBookStore.decodeText(bytes) }
            .getOrElse { String(bytes, Charsets.UTF_8) }
    }

    private fun charset(name: String): java.nio.charset.Charset = when (name.lowercase()) {
        "gb2312", "gbk", "gb18030" -> java.nio.charset.Charset.forName("GB18030")
        else -> java.nio.charset.Charset.forName(name)
    }

    private fun htmlToText(html: String): String {
        var s = html
        s = s.replace(Regex("(?is)<!--.*?-->"), "")
        s = s.replace(Regex("(?is)<(script|style|head)[^>]*>.*?</\\1\\s*>"), "")
        s = s.replace(Regex("(?i)<br\\s*/?>"), "\n")
        s = s.replace(Regex("(?i)</(p|div|h[1-6]|li|tr|section|article|blockquote|dd|dt)\\s*>"), "\n")
        s = s.replace(Regex("(?s)<[^>]+>"), "")
        s = decodeEntities(s)
        s = s.replace('\u00a0', ' ').replace("\r\n", "\n").replace('\r', '\n')

        val lines = s.split('\n')
            .map { it.replace(Regex("[ \\t\\u3000]{2,}"), " ").trim() }
            .filter { it.isNotEmpty() }
        return lines.joinToString("\n")
    }

    private fun decodeEntities(s: String): String {
        if (!s.contains('&')) return s
        var out = s
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&hellip;", "…")
            .replace("&amp;", "&")
        out = Regex("&#x([0-9a-fA-F]{1,6});").replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
        }
        out = Regex("&#(\\d{1,7});").replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
        }
        return out
    }

    private fun extractHeading(html: String): String? {
        val candidates = listOf(
            Regex("(?is)<h1[^>]*>(.*?)</h1\\s*>"),
            Regex("(?is)<h2[^>]*>(.*?)</h2\\s*>"),
            Regex("(?is)<title[^>]*>(.*?)</title\\s*>"),
        )
        for (re in candidates) {
            val raw = re.find(html)?.groupValues?.get(1) ?: continue
            val text = htmlToText(raw).replace("\n", " ").trim()
            if (text.isNotEmpty() && text.length <= 60) return text
        }
        return null
    }

    /** 去掉「第一章 xxx - 书名」里的书名尾巴，并兜底成「第 N 章」 */
    private fun cleanTitle(raw: String, index: Int): String {
        var t = raw.trim()
        val dash = t.lastIndexOf(" - ")
        if (dash > 0 && t.length - dash < 40) t = t.substring(0, dash).trim()
        if (t.isEmpty()) t = "第${index}章"
        return t
    }
}
