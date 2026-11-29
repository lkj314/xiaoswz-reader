package com.xiaoswz.reader.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书源缓存策略单测（0.22.1）。
 *
 * 这些数字直接决定「翻回上一章会不会再打一次数据库」，
 * 而数据库按 CU-hour 计费——写错一档就等于持续漏额度。
 */
class SourceCachePolicyTest {

    private val base = "https://xiaoswz.vercel.app"

    @Test
    fun `章节正文缓存最久（7 天）`() {
        val url = "$base/api/book-source?action=content&chapterId=abc123"
        assertEquals(7 * 24 * 3600L, SourceCachePolicy.maxAgeSeconds(url))
    }

    @Test
    fun `详情与目录缓存一天`() {
        assertEquals(
            24 * 3600L,
            SourceCachePolicy.maxAgeSeconds("$base/api/book-source?action=detail&bookId=x"),
        )
        assertEquals(
            24 * 3600L,
            SourceCachePolicy.maxAgeSeconds("$base/api/book-source?action=chapters&bookId=x"),
        )
    }

    @Test
    fun `搜索与列表缓存十分钟`() {
        assertEquals(
            600L,
            SourceCachePolicy.maxAgeSeconds("$base/api/book-source?action=search&query=x"),
        )
        assertEquals(600L, SourceCachePolicy.maxAgeSeconds("$base/api/books?page=1&limit=24"))
    }

    @Test
    fun `未知接口走一分钟兜底`() {
        assertEquals(60L, SourceCachePolicy.maxAgeSeconds("$base/api/health"))
        assertEquals(60L, SourceCachePolicy.maxAgeSeconds("$base/"))
    }

    @Test
    fun `生成的头部包含 max-age 与 swr`() {
        val header = SourceCachePolicy.headerFor("$base/api/book-source?action=content&chapterId=a")

        assertTrue(header.contains("max-age=604800"))
        assertTrue(header.contains("stale-while-revalidate=604800"))
        assertTrue(header.startsWith("public"))
    }

    @Test
    fun `只有章节正文算内容请求`() {
        val base = "https://xiaoswz.vercel.app"
        assertTrue(SourceCachePolicy.isContentRequest("$base/api/book-source?action=content&chapterId=a"))
        // 列表/详情必须重新校验，否则追更会停在旧数据
        assertTrue(!SourceCachePolicy.isContentRequest("$base/api/book-source?action=detail&bookId=x"))
        assertTrue(!SourceCachePolicy.isContentRequest("$base/api/books?page=1"))
    }

    @Test
    fun `离线容忍窗口不超过内容 TTL`() {
        // 离线时宁可读旧章节，但不能比「正文缓存」还旧太久，否则追更场景会误导
        assertTrue(SourceCachePolicy.OFFLINE_STALE_SECONDS <= SourceCachePolicy.CONTENT_SECONDS)
    }
}
