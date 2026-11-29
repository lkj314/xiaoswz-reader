package com.xiaoswz.reader.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 熔断器单测（0.22.1）。
 *
 * 它存在的意义：书源故障时，用户会反复点重试，而一次点击会放大成 3~5 个请求。
 * 熔断把「反复点」变成「本地立刻失败」，是保护数据库额度最直接的一招。
 */
class SourceCircuitBreakerTest {

    private val t0 = 1_700_000_000_000L

    @Test
    fun `初始放行`() {
        val breaker = SourceCircuitBreaker()

        assertTrue(breaker.canAttempt(now = t0))
        assertEquals(0, breaker.failureCount())
    }

    @Test
    fun `连续失败达阈值后熔断`() {
        val breaker = SourceCircuitBreaker(failureThreshold = 3, cooldownMs = 60_000)

        breaker.onFailure(now = t0)
        assertTrue("1 次失败不应熔断", breaker.canAttempt(now = t0))
        breaker.onFailure(now = t0)
        assertTrue("2 次失败不应熔断", breaker.canAttempt(now = t0))
        breaker.onFailure(now = t0)

        assertFalse("3 次失败应熔断", breaker.canAttempt(now = t0))
        assertEquals(60_000L, breaker.remainingCooldownMs(now = t0))
    }

    @Test
    fun `冷却结束后重新放行半个窗口再试`() {
        val breaker = SourceCircuitBreaker(failureThreshold = 2, cooldownMs = 60_000)
        breaker.onFailure(now = t0)
        breaker.onFailure(now = t0)

        assertFalse(breaker.canAttempt(now = t0 + 30_000))
        assertTrue(breaker.canAttempt(now = t0 + 60_000))
    }

    @Test
    fun `一次成功即清零`() {
        val breaker = SourceCircuitBreaker(failureThreshold = 2, cooldownMs = 60_000)
        breaker.onFailure(now = t0)
        breaker.onSuccess()

        breaker.onFailure(now = t0)

        assertTrue("成功后计数应清零，单次失败不致熔断", breaker.canAttempt(now = t0))
        assertEquals(1, breaker.failureCount())
    }

    @Test
    fun `剩余冷却时间不会为负`() {
        val breaker = SourceCircuitBreaker(failureThreshold = 1, cooldownMs = 1_000)
        breaker.onFailure(now = t0)

        assertEquals(0L, breaker.remainingCooldownMs(now = t0 + 10_000))
    }
}
