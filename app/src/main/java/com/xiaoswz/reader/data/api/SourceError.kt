package com.xiaoswz.reader.data.api

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * 书源失败的「人话」翻译（0.22.1）。
 *
 * 以前所有失败都显示「章节加载失败」四个字，用户无法判断是自己网络问题、
 * 还是书源服务端挂了（11-30 那次正是后者）。区分开之后：
 *   - 服务端故障 → 明确说「书源服务端故障」，并提示已缓存章节仍可读；
 *   - 网络/DNS → 提示检查网络；
 *   - 404 → 说明章节不存在，别再重试。
 */
object SourceError {

    /** 给用户看的文案 */
    fun describe(t: Throwable): String {
        val http = t as? retrofit2.HttpException
        if (http != null) {
            val code = http.code()
            return when {
                code == 404 -> "章节或书籍不存在（404）"
                code == 401 || code == 403 -> "书源拒绝了请求（HTTP $code）"
                code in 500..599 ->
                    "书源服务端故障（HTTP $code），请稍后重试；已缓存的章节仍可阅读"
                code == 429 -> "书源限流（HTTP 429），请稍后再试"
                else -> "书源返回异常（HTTP $code）"
            }
        }
        return when (t) {
            is UnknownHostException -> "无法连接书源（域名解析失败），请检查网络或代理"
            is SocketTimeoutException -> "书源响应超时，请稍后重试"
            is IOException -> "网络连接失败：${t.message ?: "请检查网络"}"
            else -> t.message?.takeIf { it.isNotBlank() } ?: "加载失败"
        }
    }

    /**
     * 是否属于「服务端/网络」类故障（应计入熔断）。
     * 4xx 是请求本身的问题，重试也没用，不该把书源判定为不可用。
     */
    fun isServerOrNetworkFailure(t: Throwable): Boolean {
        val http = t as? retrofit2.HttpException
        if (http != null) return http.code() >= 500 || http.code() == 429
        return t is IOException
    }
}
