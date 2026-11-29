package com.xiaoswz.reader.data.offline

import android.content.Context
import com.xiaoswz.reader.data.BookRepository
import com.xiaoswz.reader.data.cache.ChapterCacheManager
import com.xiaoswz.reader.data.model.BookDto
import com.xiaoswz.reader.data.model.ChapterDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 单本书的离线状态 */
data class OfflineBookStat(
    val slug: String,
    val title: String,
    val chapters: List<ChapterDto>,
    val cachedChapters: Int,
    val bytes: Long,
) {
    val totalChapters: Int get() = chapters.size
    val isComplete: Boolean get() = totalChapters > 0 && cachedChapters >= totalChapters
    val percent: Int get() = if (totalChapters == 0) 0 else (cachedChapters * 100 / totalChapters)
}

/**
 * 离线书库（0.22.3）。
 *
 * 背景：书源（主站 + Neon）按计算活跃时长计费，每次翻章都要唤醒数据库；
 * 而全站只有 5 本、2,655 章（约 28 MB 纯文本），且更新是「月初按卷」级别——
 * 完全可以整库搬到手机上，把「每天/每次登录都请求」变成「每月同步一次」。
 *
 * 实现上不另造存储：正文直接复用 [ChapterCacheManager] 的章节文件缓存
 * （已有 7 天 TTL、300 MB LRU、按 id 批量统计与删除），
 * 批量下载复用 [BookRepository.downloadWholeBook]（已缓存章节自动跳过、并发 3）。
 */
object OfflineLibraryManager {

    private const val META_FILE = "offline_library_meta.json"

    /** 取书库全部书目（主站只读接口，5 本一轮就够） */
    suspend fun loadBooks(repo: BookRepository): List<BookDto> =
        repo.getBooks(page = 1, sort = "latest", search = null)
            .getOrNull()?.books.orEmpty()

    /** 统计某本书的离线覆盖情况；详情拿不到时返回 null */
    suspend fun statsOf(repo: BookRepository, book: BookDto): OfflineBookStat? =
        withContext(Dispatchers.IO) {
            val slug = book.id ?: book.slug ?: return@withContext null
            val detail = repo.getBookDetail(slug).getOrNull() ?: return@withContext null
            val chapters = detail.chapters.orEmpty()
            val ids = chapters.mapNotNull { it.id }
            if (ids.isEmpty()) return@withContext null
            OfflineBookStat(
                slug = slug,
                title = detail.name ?: book.title ?: slug,
                chapters = chapters,
                cachedChapters = ChapterCacheManager.freshIdsSuspend(ids).size,
                bytes = ChapterCacheManager.sizeBytesOfSuspend(ids),
            )
        }

    /**
     * 下载（或补齐）一本书。返回本次实际新增的章节数。
     * onProgress 在主线程回调，可直接驱动 UI 进度。
     */
    suspend fun download(
        repo: BookRepository,
        stat: OfflineBookStat,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val before = ChapterCacheManager.freshIdsSuspend(stat.chapters.mapNotNull { it.id }).size
        repo.downloadWholeBook(stat.chapters) { done, total -> onProgress(done, total) }
        val after = ChapterCacheManager.freshIdsSuspend(stat.chapters.mapNotNull { it.id }).size
        (after - before).coerceAtLeast(0)
    }

    /** 删除某本书的全部离线正文 */
    suspend fun delete(stat: OfflineBookStat) {
        ChapterCacheManager.deleteChaptersSuspend(stat.chapters.mapNotNull { it.id })
    }

    // ── 同步时间（用于「数据截至」与月度提醒） ──

    fun lastSyncedAt(context: Context): Long {
        val f = File(context.filesDir, META_FILE)
        if (!f.exists()) return 0L
        return runCatching { f.readText().trim().toLongOrNull() ?: 0L }.getOrDefault(0L)
    }

    fun markSynced(context: Context, at: Long = System.currentTimeMillis()) {
        runCatching { File(context.filesDir, META_FILE).writeText(at.toString()) }
    }

    /** 距离上次同步是否已超过建议周期（30 天） */
    fun needsRefresh(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val last = lastSyncedAt(context)
        if (last <= 0L) return true
        return now - last > 30L * 24 * 60 * 60 * 1000
    }
}
