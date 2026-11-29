package com.xiaoswz.reader.data.api

/**
 * 书源响应缓存策略（0.22.1）。
 *
 * 背景：主站是 serverless + Neon，**每个请求都会唤醒数据库**，而 Neon 的计费单位是
 * 「CU × 运行小时」——请求越密，额度烧得越快（11-30 那次全额耗尽就是这么来的）。
 * 而书源返回的东西几乎都是准静态的：章节正文发布后基本不再变，详情/目录一天内也极少变。
 *
 * 所以这里做两件事：
 *   1. 给 OkHttp 装磁盘缓存；
 *   2. 用**网络拦截器**给主站响应**补上它本来没有的 Cache-Control**（主站代码我们不能动），
 *      让第二次打开同一章直接从磁盘读，一个请求都不发。
 *
 * 分层 TTL 的理由：正文要稳（7 天），详情/目录要新鲜（1 天），列表要跟得上运营（10 分钟）。
 */
object SourceCachePolicy {

    private const val MINUTE = 60L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** 章节正文：发布后基本不变，缓存最久 */
    const val CONTENT_SECONDS = 7 * DAY

    /** 书籍详情 / 目录：一天一变都算多 */
    const val DETAIL_SECONDS = DAY

    /** 书城列表：需要跟运营位，短缓存 */
    const val LIST_SECONDS = 10 * MINUTE

    /** 其它接口的兜底 */
    const val DEFAULT_SECONDS = MINUTE

    /**
     * 按 URL 决定缓存秒数。纯字符串解析，不依赖 Android，可单测。
     */
    fun maxAgeSeconds(url: String): Long {
        val path = url.substringAfter("://", url)
            .substringBefore('#')
            .substringBefore('?')
            .substringAfter('/', "")
        val query = url.substringAfter('?', "")

        return when {
            path.startsWith("api/book-source") && query.contains("action=content") -> CONTENT_SECONDS
            path.startsWith("api/book-source") &&
                (query.contains("action=detail") || query.contains("action=chapters")) -> DETAIL_SECONDS
            path.startsWith("api/book-source") && query.contains("action=search") -> LIST_SECONDS
            path.startsWith("api/books") && !path.startsWith("api/book-source") -> LIST_SECONDS
            else -> DEFAULT_SECONDS
        }
    }

    /**
     * 是否是章节正文请求。
     * 只有正文允许「过期也先用」——正文发布后不变；
     * 列表/详情若也放行 max-stale，追更列表会长期停在旧数据上（OkHttp 会连网络都不试）。
     */
    fun isContentRequest(url: String): Boolean = maxAgeSeconds(url) == CONTENT_SECONDS

    /** 生成要写进响应的 Cache-Control 头 */
    fun headerFor(url: String): String {
        val sec = maxAgeSeconds(url)
        return "public, max-age=$sec, stale-while-revalidate=$sec"
    }

    /**
     * 离线容忍窗口：断网时允许 OkHttp 使用过期缓存多久。
     * 没网时读到 7 天前的章节，也比报「加载失败」好；但不放到 30 天——
     * 过期太久的内容对「追更」场景会误导用户。
     */
    const val OFFLINE_STALE_SECONDS = 7 * DAY
}
