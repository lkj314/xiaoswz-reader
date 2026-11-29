package com.xiaoswz.reader.data.text

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 简繁转换单测（0.21.1）。
 *
 * 关键不变量：**输出长度必须等于输入长度**。标注的起止偏移是按原文记的，
 * 一旦转换改变长度（ICU 会把某些词组合并/拆分），标注就会整体错位。
 * 所以 [TextConverter.toTraditionalByTable] 既是兜底，也是最后一道保险。
 */
class TextConverterTest {

    @Test
    fun `长度严格不变是硬约束`() {
        val samples = listOf(
            "",
            "中华人民共和国",
            "他推开门，看见雪。\n第二段。",
            "ABC 123 ！？，。",
            "𠀀扩展字与 emoji 😀",
        )

        samples.forEach { input ->
            assertEquals(
                "长度被改变：$input",
                input.length,
                TextConverter.toTraditionalByTable(input).length,
            )
        }
    }

    @Test
    fun `常见简体字转成繁体`() {
        assertEquals("國與學", TextConverter.toTraditionalByTable("国与学"))
        assertEquals("龍馬精神", TextConverter.toTraditionalByTable("龙马精神"))
    }

    @Test
    fun `未收录字符原样保留`() {
        val raw = "abc 123 ，。！？ 〇"
        assertEquals(raw, TextConverter.toTraditionalByTable(raw))
    }

    @Test
    fun `已是繁体或英文不会被破坏`() {
        assertEquals("繁體字", TextConverter.toTraditionalByTable("繁體字"))
        assertEquals("Surf Reader 2.0", TextConverter.toTraditionalByTable("Surf Reader 2.0"))
    }
}
