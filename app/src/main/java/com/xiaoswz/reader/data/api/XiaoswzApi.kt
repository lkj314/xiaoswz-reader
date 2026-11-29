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

    val api: XiaoswzApi by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) {
                HttpLoggingInterceptor.Level.BASIC
            } else {
                HttpLoggingInterceptor.Level.NONE
            }
        }

        // 0.22.1：磁盘缓存 + 缓存头改写。
        // 主站是 serverless + Neon，每个请求都会唤醒数据库并按 CU-hour 计费，
        // 章节正文又基本不变——不给它缓存等于每次翻回上一章都白烧一次额度。
        val httpCache = okhttp3.Cache(
            java.io.File(com.xiaoswz.reader.data.AppContext.app.cacheDir, "source_http"),
            32L * 1024 * 1024,
        )

        // 网络拦截器：只在拿到 200 的 GET 响应上补 Cache-Control（主站自己没设）。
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

        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .cache(httpCache)
            .addInterceptor(tolerateStale)
            .addNetworkInterceptor(cacheHeader)
            .addInterceptor(logging)
            .build()

        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL + "/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(XiaoswzApi::class.java)
    }
}
