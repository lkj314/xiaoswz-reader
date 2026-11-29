package com.xiaoswz.reader.tts

/**
 * 听书会话状态（0.22.0 从 ReaderScreen 抽出）。
 *
 * 只负责两件与「时间 / 范围」有关的判断，不碰 TTS 引擎、不碰 Compose：
 *   1. 定时关闭到期与否（睡前听书必备，否则会整夜朗读耗电）
 *   2. 本章读完是否继续下一章（「只听本章」是精读场景的刚需）
 *
 * 抽出来的直接收益：这两个判断以前埋在 composable 的局部函数里，只能靠真机等 30 分钟验证；
 * 现在可以用固定时间戳跑单测。
 */
class TtsSession {

    enum class Range {
        /** 只读当前章，读完即停 */
        CHAPTER,

        /** 顺读全书，读完自动下一章 */
        BOOK,
    }

    var range: Range = Range.BOOK

    /** 0 表示未设定时关闭 */
    private var sleepUntilMs: Long = 0L

    /**
     * 设定定时关闭。[minutes] <= 0 表示取消。
     * 已在计时中再次设定会覆盖（用户常见的「再延 15 分钟」）。
     */
    fun setSleepTimer(minutes: Int, now: Long = System.currentTimeMillis()) {
        sleepUntilMs = if (minutes <= 0) 0L else now + minutes * 60_000L
    }

    fun cancelSleepTimer() {
        sleepUntilMs = 0L
    }

    fun hasSleepTimer(): Boolean = sleepUntilMs > 0L

    /** 到期即返回 true（now >= 设定时刻即算到期，边界归"已到期"）；未设定时永远 false */
    fun isSleepExpired(now: Long = System.currentTimeMillis()): Boolean =
        sleepUntilMs > 0L && now >= sleepUntilMs

    /** 剩余毫秒，未设定返回 0 */
    fun remainingSleepMs(now: Long = System.currentTimeMillis()): Long =
        if (sleepUntilMs <= 0L) 0L else (sleepUntilMs - now).coerceAtLeast(0L)

    /** 本章读完是否应该续读下一章 */
    fun shouldContinueToNextChapter(): Boolean = range == Range.BOOK
}
