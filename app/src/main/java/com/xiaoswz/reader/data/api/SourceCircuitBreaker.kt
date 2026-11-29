package com.xiaoswz.reader.data.api

/**
 * 书源熔断器（0.22.1）。
 *
 * 真实故障里发生过的事：主站返回 500 后，用户会本能地反复点「重试」，
 * 而阅读器一次进章还会连带预取前后章、追加下一章——**每一次点击都会放大成 3~5 个请求**，
 * 每个请求都会在服务端唤醒数据库。数据库本来就已在恢复边缘，这种放大是最该避免的。
 *
 * 策略：连续失败达到阈值后，在冷却窗口内**直接快速失败**（本地报错，不发请求），
 * 冷却结束再放一个请求去试探；成功即清零。
 *
 * 纯逻辑、无 Android 依赖，时间由调用方注入，可单测。
 */
class SourceCircuitBreaker(
    private val failureThreshold: Int = 3,
    private val cooldownMs: Long = 60_000L,
) {

    private var consecutiveFailures = 0
    private var openUntilMs = 0L

    /** 是否允许发请求 */
    @Synchronized
    fun canAttempt(now: Long = System.currentTimeMillis()): Boolean = now >= openUntilMs

    @Synchronized
    fun onSuccess() {
        consecutiveFailures = 0
        openUntilMs = 0L
    }

    @Synchronized
    fun onFailure(now: Long = System.currentTimeMillis()) {
        consecutiveFailures++
        if (consecutiveFailures >= failureThreshold) {
            openUntilMs = now + cooldownMs
        }
    }

    /** 冷却剩余毫秒（0 表示已放行） */
    @Synchronized
    fun remainingCooldownMs(now: Long = System.currentTimeMillis()): Long =
        (openUntilMs - now).coerceAtLeast(0L)

    @Synchronized
    fun failureCount(): Int = consecutiveFailures
}
