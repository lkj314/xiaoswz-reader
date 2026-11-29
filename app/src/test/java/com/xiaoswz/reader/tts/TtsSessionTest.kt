package com.xiaoswz.reader.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 听书会话状态单测（0.22.0）：定时关闭与朗读范围。
 *
 * 这两条以前只能靠"设 30 分钟、等半小时"来验证，现在用固定时间戳秒测。
 */
class TtsSessionTest {

    private val t0 = 1_700_000_000_000L

    @Test
    fun `默认顺读全书`() {
        assertTrue(TtsSession().shouldContinueToNextChapter())
    }

    @Test
    fun `选只读本章时读完即停`() {
        val session = TtsSession().apply { range = TtsSession.Range.CHAPTER }

        assertFalse(session.shouldContinueToNextChapter())
    }

    @Test
    fun `定时关闭到点才失效`() {
        val session = TtsSession()
        session.setSleepTimer(30, now = t0)

        assertFalse("刚设定不应到期", session.isSleepExpired(now = t0 + 1_000))
        assertFalse("差 1 秒不算到期", session.isSleepExpired(now = t0 + 30 * 60_000L - 1))
        assertTrue("到点即失效", session.isSleepExpired(now = t0 + 30 * 60_000L))
        assertTrue(session.isSleepExpired(now = t0 + 60 * 60_000L))
    }

    @Test
    fun `未设定定时时永不到期`() {
        val session = TtsSession()

        assertFalse(session.hasSleepTimer())
        assertFalse(session.isSleepExpired(now = t0 + 24 * 60 * 60_000L))
        assertEquals(0L, session.remainingSleepMs(now = t0))
    }

    @Test
    fun `再次设定会覆盖剩余时间`() {
        val session = TtsSession()
        session.setSleepTimer(60, now = t0)
        session.setSleepTimer(15, now = t0 + 5 * 60_000L) // 已过 5 分钟，再延 15 分钟

        assertEquals(15 * 60_000L, session.remainingSleepMs(now = t0 + 5 * 60_000L))
    }

    @Test
    fun `取消后不再计时`() {
        val session = TtsSession()
        session.setSleepTimer(15, now = t0)
        session.cancelSleepTimer()

        assertFalse(session.hasSleepTimer())
        assertFalse(session.isSleepExpired(now = t0 + 60 * 60_000L))
    }

    @Test
    fun `传 0 或负数视为取消`() {
        val session = TtsSession()
        session.setSleepTimer(0, now = t0)
        assertFalse(session.hasSleepTimer())

        session.setSleepTimer(-5, now = t0)
        assertFalse(session.hasSleepTimer())
    }
}
