package com.xiaoswz.reader.data.localbook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/**
 * 本地书文本层单测（0.21.0）：编码探测 + 分章。
 *
 * 这两步是「导入成功但满屏乱码 / 只有一章」的根因区，且完全没有 UI 反馈，
 * 所以优先用 JVM 用例钉住行为。
 */
class LocalBookTextTest {

    @Test
    fun `UTF-8 BOM 会被剥离`() {
        val raw = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            "第一章 风起".toByteArray(Charsets.UTF_8)
        assertEquals("第一章 风起", LocalBookStore.decodeText(raw))
    }

    @Test
    fun `GBK 文本按 GBK 解码而不是乱码`() {
        val text = "第一章 风起\n正文内容。"
        val bytes = text.toByteArray(Charset.forName("GBK"))
        assertEquals(text, LocalBookStore.decodeText(bytes))
    }

    @Test
    fun `标准章节标题能被切分`() {
        val text = """
            第一章 风起
            正文一。
            第二章 云涌
            正文二。
        """.trimIndent()

        val (titles, bodies) = LocalBookStore.splitChapters(text)

        assertEquals(2, titles.size)
        assertEquals("第一章 风起", titles[0])
        assertEquals("第二章 云涌", titles[1])
        assertEquals("正文一。", bodies[0])
        assertEquals("正文二。", bodies[1])
    }

    @Test
    fun `超过四十字的前言单独成章`() {
        val preface = "这是一段很长的开场说明，".repeat(6)
        val text = preface + "\n第一章 风起\n正文一。\n第二章 云涌\n正文二。"

        val (titles, _) = LocalBookStore.splitChapters(text)

        assertEquals(3, titles.size)
        assertEquals("前言", titles[0])
    }

    @Test
    fun `没有章节标记时按四千字切块`() {
        val text = "啊".repeat(9000)

        val (titles, bodies) = LocalBookStore.splitChapters(text)

        assertEquals(3, titles.size)
        assertEquals("第1节", titles[0])
        assertEquals(4000, bodies[0].length)
        assertEquals(4000, bodies[1].length)
        assertEquals(1000, bodies[2].length)
    }

    @Test
    fun `空白文本返回空结果而不是异常`() {
        val (titles, bodies) = LocalBookStore.splitChapters("   \n\n  ")

        assertTrue(titles.isEmpty())
        assertTrue(bodies.isEmpty())
    }
}
