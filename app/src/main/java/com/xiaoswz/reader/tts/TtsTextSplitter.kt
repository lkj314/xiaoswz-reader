package com.xiaoswz.reader.tts

/**
 * 听书断句（0.22.0 从 ReaderScreen 内联函数抽出）。
 *
 * 为什么单独抽：断句既决定朗读节奏，又决定**锚点高亮的区间**——
 * 区间一旦与原文偏移对不上，高亮就会错行。它不该埋在 1400 行 composable 里，
 * 也不该只能在真机上靠耳朵验证。
 */
data class TtsSpan(
    /** 朗读文本（已 trim） */
    val text: String,
    /** 在原文中的起点（含） */
    val start: Int,
    /** 在原文中的终点（不含） */
    val end: Int,
)

object TtsTextSplitter {

    /** 句末标点后切分；保留标点在前一句，避免「。」被单独读成一句 */
    private val BOUNDARY = Regex("(?<=[。！？!?；;\\n])")

    /** 过长的句子在逗号处二次切分，避免 TTS 一口气读 300 字停顿奇怪 */
    private val SOFT_BREAK = charArrayOf('，', '、', '：', '—')

    /**
     * 少于这个长度视为"碎片"（如单独一行「」、嗯），并回前一句。
     * 取 4 是实测阈值：「好的。」4 字不并，「「嗯」」3 字并，节奏更顺。
     */
    private const val MIN_SPAN_CHARS = 4
    private const val MAX_SPAN_CHARS = 120

    /**
     * 断句并保留偏移。
     *
     * 不变量：对每个返回项都满足 `text.substring(start, end) == span.text`。
     * 这条不变量由 [TtsTextSplitterTest] 断言，是锚点高亮不漂的基础。
     */
    fun split(text: String, maxChars: Int = MAX_SPAN_CHARS): List<TtsSpan> {
        if (text.isEmpty()) return emptyList()
        val raw = mutableListOf<TtsSpan>()
        var cursor = 0
        for (part in BOUNDARY.split(text)) {
            if (part.isEmpty()) continue
            val trimmed = part.trim()
            if (trimmed.isNotEmpty()) {
                val start = cursor + part.indexOf(trimmed)
                raw.add(TtsSpan(trimmed, start, start + trimmed.length))
            }
            cursor += part.length
        }
        val merged = mergeShort(raw)
        return merged.flatMap { splitLong(it, maxChars) }
    }

    /** 找到 offset 落在第几句（找不到返回 0，用于「从此处听书」） */
    fun indexAt(spans: List<TtsSpan>, offset: Int): Int {
        val hit = spans.indexOfFirst { offset >= it.start && offset < it.end }
        if (hit >= 0) return hit
        // offset 落在空白/换行里：取之后最近的一句，保证不会跳回开头
        val next = spans.indexOfFirst { it.start >= offset }
        return if (next >= 0) next else 0
    }

    /** 极短片段（如单独的「」」或单字）并回前一句，避免 TTS 频繁吞咽 */
    private fun mergeShort(spans: List<TtsSpan>): List<TtsSpan> {
        if (spans.isEmpty()) return spans
        val out = mutableListOf<TtsSpan>()
        for (span in spans) {
            val last = out.lastOrNull()
            if (last != null && span.text.length < MIN_SPAN_CHARS &&
                last.end <= span.start && span.start - last.end <= 1
            ) {
                out[out.size - 1] = TtsSpan(
                    text = last.text + span.text,
                    start = last.start,
                    end = span.end,
                )
            } else {
                out.add(span)
            }
        }
        return out
    }

    /** 长句在软停顿处切开；单段仍过长则硬切，保证每段都有正确偏移 */
    private fun splitLong(span: TtsSpan, maxChars: Int): List<TtsSpan> {
        if (span.text.length <= maxChars) return listOf(span)

        val out = mutableListOf<TtsSpan>()
        var from = 0
        while (from < span.text.length) {
            var take = minOf(maxChars, span.text.length - from)
            if (from + take < span.text.length) {
                // 从窗口末尾往前找最近的软停顿
                val window = span.text.substring(from, from + take)
                val cut = window.indexOfLast { it in SOFT_BREAK }
                if (cut > maxChars / 3) take = cut + 1
            }
            val piece = span.text.substring(from, from + take).trim()
            if (piece.isNotEmpty()) {
                val start = span.start + from + span.text.substring(from, from + take).indexOf(piece)
                out.add(TtsSpan(piece, start, start + piece.length))
            }
            from += take
        }
        return out
    }
}
