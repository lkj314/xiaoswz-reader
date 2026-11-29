package com.xiaoswz.reader.data.localbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * EPUB 解析器单测（0.21.0 首次落地的安卓侧单元测试）。
 *
 * 为什么先测这里：本地书导入没有 UI 反馈，解析错一处就是「导入成功但内容乱/缺章」，
 * 而这种问题在版本迭代里最容易悄悄复发。用例全部在 JVM 上跑，不需要真机。
 */
class EpubParserTest {

    @Test
    fun `解析标准 epub3 得到标题作者与正文`() {
        val bytes = buildEpub(
            "META-INF/container.xml" to CONTAINER,
            "OEBPS/content.opf" to opf(),
            "OEBPS/nav.xhtml" to """
                <?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml"><body>
                  <nav><ol><li><a href="ch1.xhtml">第一章</a></li></ol></nav>
                </body></html>
            """.trimIndent(),
            "OEBPS/ch1.xhtml" to """
                <html><head><title>占位</title></head><body>
                <h1>第一章 起源</h1>
                <p>他推开门，&amp;看见雪。</p>
                <p>第二段&nbsp;文字。</p>
                </body></html>
            """.trimIndent(),
            "OEBPS/ch2.xhtml" to """
                <html><head><title>第二章 归途 - 测试书</title></head><body>
                <p>归途很长。</p>
                </body></html>
            """.trimIndent(),
        )

        val book = EpubParser.parse(bytes)

        assertEquals("测试书", book.title)
        assertEquals("某作者", book.author)
        // nav 页不算正文 → 只剩两章
        assertEquals(2, book.chapters.size)
        assertEquals("第一章 起源", book.chapters[0].title)
        assertTrue(book.chapters[0].text.contains("他推开门，&看见雪。"))
        assertTrue(book.chapters[0].text.contains("第二段 文字。"))
        // 标签必须被剥掉
        assertFalse(book.chapters[0].text.contains("<p>"))
        // 书名尾巴要被去掉
        assertEquals("第二章 归途", book.chapters[1].title)
        assertEquals("归途很长。", book.chapters[1].text)
    }

    @Test
    fun `没有 container_xml 时回退到查找 opf`() {
        val bytes = buildEpub(
            "content.opf" to opf(),
            "ch1.xhtml" to "<html><body><h1>唯一一章</h1><p>正文内容足够长。</p></body></html>",
        )

        val book = EpubParser.parse(bytes)

        assertEquals(1, book.chapters.size)
        assertEquals("唯一一章", book.chapters[0].title)
    }

    @Test
    fun `跳过多媒体清单项并忽略不存在的章节文件`() {
        val bytes = buildEpub(
            "META-INF/container.xml" to CONTAINER,
            "OEBPS/content.opf" to opf(extraManifest = """<item id="img" href="cover.jpg" media-type="image/jpeg"/>"""),
            "OEBPS/ch1.xhtml" to "<html><body><h1>一</h1><p>内容内容内容。</p></body></html>",
        )

        val book = EpubParser.parse(bytes)

        assertEquals(1, book.chapters.size)
    }

    @Test(expected = IllegalStateException::class)
    fun `非 epub 数据直接失败而不是静默产出空书`() {
        EpubParser.parse("这不是压缩包，只是一段普通文本".toByteArray())
    }

    @Test
    fun `清洗多余空白与实体`() {
        val bytes = buildEpub(
            "META-INF/container.xml" to CONTAINER,
            "OEBPS/content.opf" to opf(),
            "OEBPS/ch1.xhtml" to """
                <html><body><h1>标题</h1>
                <p>第一行&#12290;</p>
                <p>&#x7B2C;二行&hellip;</p>
                <div></div>
                </body></html>
            """.trimIndent(),
            "OEBPS/ch2.xhtml" to "<html><body><h1>二</h1><p>正文。</p></body></html>",
        )

        val text = EpubParser.parse(bytes).chapters[0].text

        assertTrue(text.contains("第一行。"))
        assertTrue(text.contains("第二行…"))
        assertFalse(text.contains("<"))
    }

    // ── 工具 ──

    private fun opf(extraManifest: String = ""): String {
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>测试书</dc:title>
                <dc:creator>某作者</dc:creator>
              </metadata>
              <manifest>
                <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                <item id="c2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
                $extraManifest
              </manifest>
              <spine>
                <itemref idref="nav"/>
                <itemref idref="c1"/>
                <itemref idref="c2"/>
              </spine>
            </package>
        """.trimIndent()
    }

    private fun buildEpub(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val CONTAINER = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """
    }
}
