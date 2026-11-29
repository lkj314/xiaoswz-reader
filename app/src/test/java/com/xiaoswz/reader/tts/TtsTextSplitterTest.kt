package com.xiaoswz.reader.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 断句单测（0.22.0）。
 *
 * 最重要的不是"切得对不对"，而是**偏移对得上**——锚点高亮用的是 start/end，
 * 一旦与原文错位，朗读到第三句时高亮就跑到第五句去了，而这类问题在真机上很难复现。
 */
class TtsTextSplitterTest {

    @Test
    fun `偏移与原文严格对齐`() {
        val text = "第一句。第二句！第三句？\n第四句；第五句"

        val spans = TtsTextSplitter.split(text)

        assertTrue(spans.size >= 4)
        spans.forEach { span ->
            assertEquals(span.text, text.substring(span.start, span.end))
        }
    }

    @Test
    fun `按句末标点切分且保留标点`() {
        val spans = TtsTextSplitter.split("他推开门。看见雪！")

        assertEquals(listOf("他推开门。", "看见雪！"), spans.map { it.text })
    }

    @Test
    fun `超长句在逗号处二次切分`() {
        val long = "这是一段很长的句子，" + "中间没有句号".repeat(20) + "。"
        val spans = TtsTextSplitter.split(long, maxChars = 40)

        assertTrue("长句应被切开", spans.size > 1)
        spans.forEach { span ->
            assertTrue("单片不应超过上限太多：${span.text.length}", span.text.length <= 41)
            assertEquals(span.text, long.substring(span.start, span.end))
        }
    }

    @Test
    fun `极短片段并入前句避免频繁吞咽`() {
        val spans = TtsTextSplitter.split("好的。「嗯」")
        // 「」2 个字，会被并回前句而不是单独读
        assertEquals(1, spans.size)
        assertEquals("好的。「嗯」", spans[0].text)
    }

    @Test
    fun `空文本返回空列表`() {
        assertTrue(TtsTextSplitter.split("").isEmpty())
        assertTrue(TtsTextSplitter.split("   \n  ").isEmpty())
    }

    @Test
    fun `从偏移定位句子`() {
        val text = "第一句。第二句。第三句。"
        val spans = TtsTextSplitter.split(text)

        assertEquals(0, TtsTextSplitter.indexAt(spans, 0))
        assertEquals(1, TtsTextSplitter.indexAt(spans, text.indexOf("第二")))
        assertEquals(2, TtsTextSplitter.indexAt(spans, text.indexOf("第三")))
        // 越界时兜底到第一句，不会崩
        assertEquals(0, TtsTextSplitter.indexAt(spans, 9999))
    }
}
