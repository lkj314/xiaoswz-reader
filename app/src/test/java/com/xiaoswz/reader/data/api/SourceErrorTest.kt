package com.xiaoswz.reader.data.api

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 错误翻译单测（0.22.1）。
 *
 * 这次故障里用户只看到「章节加载失败」四个字，完全无法判断是书源挂了还是自己网络问题。
 * 这些用例锁住的是「说人话」与「该不该熔断」两件事。
 */
class SourceErrorTest {

    private fun http(code: Int, body: String = """{"error":"服务器错误"}"""): HttpException =
        HttpException(
            Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())),
        )

    @Test
    fun `5xx 明确说是服务端故障并提示缓存可读`() {
        val msg = SourceError.describe(http(500))

        assertTrue(msg.contains("服务端故障"))
        assertTrue(msg.contains("500"))
        assertTrue(msg.contains("缓存"))
    }

    @Test
    fun `404 说章节不存在`() {
        assertTrue(SourceError.describe(http(404)).contains("不存在"))
    }

    @Test
    fun `域名解析失败与超时区分开`() {
        assertTrue(SourceError.describe(UnknownHostException("x")).contains("域名"))
        assertTrue(SourceError.describe(SocketTimeoutException()).contains("超时"))
    }

    @Test
    fun `普通网络异常给出原因`() {
        assertTrue(SourceError.describe(IOException("broken pipe")).contains("网络"))
    }

    @Test
    fun `只有服务端与网络故障才计入熔断`() {
        assertTrue(SourceError.isServerOrNetworkFailure(http(500)))
        assertTrue(SourceError.isServerOrNetworkFailure(http(503)))
        assertTrue(SourceError.isServerOrNetworkFailure(IOException("timeout")))

        // 4xx 与参数错误属于请求本身的问题，重试无用，不应把书源判成不可用
        assertFalse(SourceError.isServerOrNetworkFailure(http(404)))
        assertFalse(SourceError.isServerOrNetworkFailure(http(400)))
        assertFalse(SourceError.isServerOrNetworkFailure(IllegalArgumentException("章节ID为空")))
    }
}
