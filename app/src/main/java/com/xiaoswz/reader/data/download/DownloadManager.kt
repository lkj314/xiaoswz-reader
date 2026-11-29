package com.xiaoswz.reader.data.download

import com.xiaoswz.reader.data.AppContext
import com.xiaoswz.reader.data.BookRepository
import com.xiaoswz.reader.data.cache.ChapterCacheManager
import com.xiaoswz.reader.data.model.ChapterDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 整本离线下载的统一入口 + 任务账本（0.20.6）。
 *
 * 为什么要这一层：原先下载入口在详情页 ViewModel 内部，进度随页面销毁而消失，
 * 下完也找不到、删不掉。现在把任务持久化到 `files/downloads.json`，
 * 提供「下载中心」列表 / 进度 / 暂停 / 继续 / 删除。
 *
 * 断点续传靠既有语义天然实现：downloadWholeBook 对已缓存且新鲜的章节直接跳过，
 * 因此「继续」= 重新走一遍，已下的不会重复拉。
 */
object DownloadManager {
    const val STATUS_RUNNING = "running"
    const val STATUS_DONE = "done"
    const val STATUS_PAUSED = "paused"
    const val STATUS_FAILED = "failed"

    @Serializable
    data class Record(
        val slug: String,
        val title: String,
        val coverUrl: String? = null,
        val total: Int = 0,
        val done: Int = 0,
        val status: String = STATUS_RUNNING,
        val updatedAt: Long = 0L,
        /** 该书章节 id，用于按书删除缓存与统计占用（离线也能删） */
        val chapterIds: List<String> = emptyList(),
    ) {
        val progress: Float
            get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
        val isActive: Boolean
            get() = status == STATUS_RUNNING
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val writeLock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = mutableMapOf<String, Job>()
    private var loaded = false

    private val _records = MutableStateFlow<List<Record>>(emptyList())
    val records: StateFlow<List<Record>> = _records.asStateFlow()

    private fun file() = File(AppContext.app.filesDir, "downloads.json")

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            _records.value = runCatching {
                val f = file()
                if (!f.exists()) emptyList()
                else json.decodeFromString(ListSerializer(Record.serializer()), f.readText())
            }.getOrDefault(emptyList())
            loaded = true
        }
    }

    private fun persist() {
        val snapshot = _records.value
        synchronized(writeLock) {
            runCatching {
                val target = file()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(json.encodeToString(ListSerializer(Record.serializer()), snapshot))
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    target.writeText(tmp.readText())
                    tmp.delete()
                }
            }
        }
    }

    private fun upsert(record: Record) {
        ensureLoaded()
        _records.value = _records.value
            .filterNot { it.slug == record.slug } + record
        persist()
    }

    private fun current(slug: String): Record? {
        ensureLoaded()
        return _records.value.firstOrNull { it.slug == slug }
    }

    /**
     * 开始（或继续）下载一本书。已缓存章节自动跳过。
     * 重复调用对同一本书会被忽略，避免并发重复拉取。
     */
    fun start(
        slug: String,
        title: String,
        coverUrl: String?,
        chapters: List<ChapterDto>,
        repository: BookRepository = BookRepository(),
    ) {
        ensureLoaded()
        if (chapters.isEmpty()) return
        if (jobs[slug]?.isActive == true) return

        val ids = chapters.mapNotNull { it.id }
        val prevDone = current(slug)?.takeIf { it.total == ids.size }?.done ?: 0
        upsert(
            Record(
                slug = slug,
                title = title,
                coverUrl = coverUrl,
                total = ids.size,
                done = prevDone.coerceAtMost(ids.size),
                status = STATUS_RUNNING,
                updatedAt = System.currentTimeMillis(),
                chapterIds = ids,
            ),
        )

        jobs[slug] = scope.launch {
            try {
                var lastPersisted = -1
                repository.downloadWholeBook(chapters) { done, total ->
                    // 节流落盘：每 5% 或完成时写一次，避免几百章逐章写 JSON
                    val step = (total / 20).coerceAtLeast(1)
                    if (done == total || done - lastPersisted >= step) {
                        lastPersisted = done
                        upsert(
                            Record(
                                slug = slug,
                                title = title,
                                coverUrl = coverUrl,
                                total = total,
                                done = done,
                                status = STATUS_RUNNING,
                                updatedAt = System.currentTimeMillis(),
                                chapterIds = ids,
                            ),
                        )
                    }
                }
                val finished = current(slug)?.copy(
                    total = ids.size,
                    done = ids.size,
                    status = STATUS_DONE,
                    updatedAt = System.currentTimeMillis(),
                )
                if (finished != null) upsert(finished)
                ChapterCacheManager.evictNowSuspend()
            } catch (e: CancellationException) {
                current(slug)?.let { r ->
                    upsert(r.copy(status = STATUS_PAUSED, updatedAt = System.currentTimeMillis()))
                }
                throw e
            } catch (e: Exception) {
                current(slug)?.let { r ->
                    upsert(r.copy(status = STATUS_FAILED, updatedAt = System.currentTimeMillis()))
                }
            } finally {
                jobs.remove(slug)
            }
        }
    }

    /** 暂停：取消协程，保留已下载章节，状态置 paused */
    fun pause(slug: String) {
        jobs.remove(slug)?.cancel()
        current(slug)?.let {
            upsert(it.copy(status = STATUS_PAUSED, updatedAt = System.currentTimeMillis()))
        }
    }

    /** 删除：取消任务 + 移除记录 + 删掉该书的章节缓存文件 */
    fun delete(slug: String) {
        ensureLoaded()
        jobs.remove(slug)?.cancel()
        val rec = current(slug)
        _records.value = _records.value.filterNot { it.slug == slug }
        persist()
        rec?.chapterIds?.takeIf { it.isNotEmpty() }?.let { ids ->
            scope.launch { ChapterCacheManager.deleteChaptersSuspend(ids) }
        }
    }

    /** 该书记录对应的缓存占用（字节） */
    suspend fun bytesOf(record: Record): Long =
        ChapterCacheManager.sizeBytesOfSuspend(record.chapterIds)

    /** 全部章节缓存占用（字节），供缓存管理展示 */
    suspend fun totalCacheBytes(): Long =
        ChapterCacheManager.sizeBytesSuspend()
}
