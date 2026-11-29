package com.xiaoswz.reader.data.api

import com.xiaoswz.reader.BuildConfig
import com.xiaoswz.reader.data.model.BookDetailDto
import com.xiaoswz.reader.data.model.BookListResponse
import com.xiaoswz.reader.data.model.ChapterContentDto
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * 冲浪中文网公开 API
 * 全部为只读接口，无需登录
 */
interface XiaoswzApi {

    /** 书城列表：sort=latest(最新) / popular(热门)，search 为搜索关键词 */
    @GET("api/books")
    suspend fun getBooks(
        @Query("page") page: Int,
        @Query("limit") limit: Int = 24,
        @Query("sort") sort: String = "latest",
        @Query("search") search: String? = null,
    ): BookListResponse

    /** 书籍详情（含完整目录），bookId 传书籍 slug */
    @GET("api/book-source")
    suspend fun getBookDetail(
        @Query("action") action: String = "detail",
        @Query("bookId") bookId: String,
    ): BookDetailDto

    /** 章节正文（纯文本，服务端已解压） */
    @GET("api/book-source")
    suspend fun getChapterContent(
        @Query("action") action: String = "content",
        @Query("chapterId") chapterId: String,
    ): ChapterContentDto
}

object ApiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val client: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        // 0.22.1：磁盘缓存 + 缓存头改写。
        // 书源是 serverless + Neon，每个请求都会唤醒数据库并按 CU-hour 计费，
        // 章节正文又基本不变——不给它缓存等于每次翻回上一章都白烧一次额度。
        val httpCache = okhttp3.Cache(
            java.io.File(com.xiaoswz.reader.data.AppContext.app.cacheDir, "source_http"),
            32L * 1024 * 1024,
        )

        // 网络拦截器：只在拿到 200 的 GET 响应上补 Cache-Control。
        // 必须用 network interceptor，否则拿不到「即将写入缓存」的那份响应。
        val cacheHeader = okhttp3.Interceptor { chain ->
            val req = chain.request()
            val resp = chain.proceed(req)
            if (req.method == "GET" && resp.code == 200) {
                resp.newBuilder()
                    .header("Cache-Control", SourceCachePolicy.headerFor(req.url.toString()))
                    .removeHeader("Pragma")
                    .build()
            } else {
                resp
            }
        }

        // 应用拦截器：允许使用过期缓存（离线/书源故障时，旧章节比报错有用）
        val tolerateStale = okhttp3.Interceptor { chain ->
            val req = chain.request()
            // 仅章节正文允许吃过期缓存；列表/详情必须照常过期刷新，否则追更会停在旧数据
            if (req.method != "GET" || !SourceCachePolicy.isContentRequest(req.url.toString())) {
                return@Interceptor chain.proceed(req)
            }
            val withStale = req.newBuilder()
                .header(
                    "Cache-Control",
                    "public, max-stale=${SourceCachePolicy.OFFLINE_STALE_SECONDS}",
                )
                .build()
            chain.proceed(withStale)
        }

        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .cache(httpCache)
            .addInterceptor(tolerateStale)
            .addNetworkInterceptor(cacheHeader)
            .addInterceptor(logging)
            .build()
    }

    /** 直连主站（永不改变）：代理不可用时的兜底 */
    val direct: XiaoswzApi by lazy { build(BuildConfig.API_BASE_URL) }

    /** 非空表示书源请求改走独立后端代理（0.22.2） */
    @Volatile
    private var proxyBase: String? = null

    /** 代理生效后的客户端；为 null 时 api 回落 direct（保持懒加载语义，避免过早碰 AppContext） */
    @Volatile
    private var proxyApi: XiaoswzApi? = null

    /** 当前生效的书源客户端 */
    val api: XiaoswzApi
        get() = proxyApi ?: direct

    fun isUsingProxy(): Boolean = proxyBase != null

    fun setProxyBase(base: String?) {
        val normalized = base?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
        proxyBase = normalized
        proxyApi = normalized?.let { build(it) }
    }

    /**
     * 先探后端健康再启用代理（0.22.2）。
     *
     * 为什么必须先探：书源一旦全部改走代理，后端域名不可达就等于「书源整体不可用」。
     * 探测失败就保持直连主站，行为与 0.22.1 完全一致，不会更差。
     */
    suspend fun enableProxyIfReachable(base: String, timeoutMs: Long = 2500) {
        val normalized = base.trim().trimEnd('/')
        if (normalized.isEmpty()) return
        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val probe = OkHttpClient.Builder()
                    .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .build()
                val req = okhttp3.Request.Builder()
                    .url(normalized + "/api/health")
                    .get()
                    .build()
                probe.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
        }
        if (ok) setProxyBase(normalized)
    }

    /**
     * 书源调用统一入口：代理失败时自动回退直连。
     * 只对 5xx / 网络类故障回退（4xx 是请求本身的问题，换条路也一样）。
     */
    suspend fun <T> call(block: suspend (XiaoswzApi) -> T): T {
        return try {
            block(api)
        } catch (e: Throwable) {
            if (isUsingProxy() && SourceError.isServerOrNetworkFailure(e)) {
                block(direct)
            } else {
                throw e
            }
        }
    }

    private fun build(baseUrl: String): XiaoswzApi = Retrofit.Builder()
        .baseUrl(baseUrl.trimEnd('/') + "/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(XiaoswzApi::class.java)
}
