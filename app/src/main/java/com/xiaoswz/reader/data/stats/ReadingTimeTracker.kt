package com.xiaoswz.reader.data.stats

import android.content.Context
import android.os.SystemClock
import com.xiaoswz.reader.data.api.BOOK_SOURCE_MAIN
import com.xiaoswz.reader.data.social.SocialRepository

/**
 * 阅读计时与上报（0.20.6 新增）。
 *
 * 口径（与蓝图一致）：
 * - **只计前台可见**：ON_START 起算，ON_STOP / 退出阅读器结算；后台与锁屏不计。
 * - **单次停留 ≥ 30s 才计入**：翻两页就退出的碎片不污染统计。
 * - **单次封顶 6h**：防挂机刷时长。
 *
 * 机制：先落 SharedPreferences（离线也计），联网时分片补传；上传成功才清待传项，
 * 失败保留到下次，避免弱网丢时长。上报失败不会阻塞阅读。
 */
object ReadingTimeTracker {
    private const val PREFS = "reading_time"
    private const val KEY_TOTAL_SEC = "total_sec"
    private const val KEY_PENDING_PREFIX = "pending_"
    private const val SEP = "|"
    private const val MIN_SESSION_SEC = 30L
    private const val MAX_SESSION_SEC = 6L * 60 * 60
    /** 后端单次上报上限按 1h 切片，避免大数值被拒 */
    private const val CHUNK_SEC = 60L * 60

    private var startElapsed = 0L
    private var trackingBookId: String? = null
    private var trackingSourceId: String = BOOK_SOURCE_MAIN

    /** 阅读器进入前台时调用（可重复调用，同书不会重置起点） */
    fun onVisible(bookId: String, bookSourceId: String = BOOK_SOURCE_MAIN) {
        if (bookId.isBlank()) return
        if (trackingBookId == bookId) return
        // 换书但没走 onHidden（异常路径）：放弃上一段的计时，不记脏数据
        trackingBookId = bookId
        trackingSourceId = bookSourceId
        startElapsed = SystemClock.elapsedRealtime()
    }

    /** 离开前台 / 退出阅读器时调用，结算并落盘 */
    fun onHidden(context: Context) {
        val bookId = trackingBookId ?: return
        val elapsedSec = (SystemClock.elapsedRealtime() - startElapsed) / 1000
        trackingBookId = null
        startElapsed = 0L
        if (elapsedSec < MIN_SESSION_SEC) return

        val sec = minOf(elapsedSec, MAX_SESSION_SEC)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pendingKey = KEY_PENDING_PREFIX + trackingSourceId + SEP + bookId
        prefs.edit()
            .putLong(KEY_TOTAL_SEC, prefs.getLong(KEY_TOTAL_SEC, 0L) + sec)
            .putLong(pendingKey, prefs.getLong(pendingKey, 0L) + sec)
            .apply()
    }

    /** 本地累计秒数（离线时统计页用它兜底） */
    fun localTotalSeconds(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_TOTAL_SEC, 0L)

    /** 是否有待上传时长 */
    fun hasPending(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys
            .any { it.startsWith(KEY_PENDING_PREFIX) }

    /**
     * 补传待上报时长。需登录态；未登录时后端返回失败，待传项保留，不丢数据。
     * 可安全重复调用（幂等：成功即清）。
     */
    suspend fun flush(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val pending = prefs.all.entries
            .filter { it.key.startsWith(KEY_PENDING_PREFIX) }
            .mapNotNull { e -> (e.value as? Long)?.let { e.key to it } }
            .filter { it.second > 0 }
        if (pending.isEmpty()) return

        for ((key, total) in pending) {
            val parts = key.removePrefix(KEY_PENDING_PREFIX).split(SEP)
            val sourceId = parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: BOOK_SOURCE_MAIN
            val bookId = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: continue

            var remaining = total
            var allOk = true
            while (remaining > 0) {
                val chunk = minOf(remaining, CHUNK_SEC).toInt()
                val ok = SocialRepository
                    .postReadingSession(sourceId, bookId, chunk)
                    .isSuccess
                if (!ok) {
                    allOk = false
                    break
                }
                remaining -= chunk
            }
            if (allOk) {
                prefs.edit().remove(key).apply()
            } else if (remaining != total) {
                // 部分成功：只回写未上传部分，避免重复计
                prefs.edit().putLong(key, remaining).apply()
            }
        }
    }
}
