package com.xiaoswz.reader.data.bookshelf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 「+N 章」增量计算单测（0.21.1）。
 *
 * 这段逻辑决定首页追更区显示 `+20 章` 还是 `已读完`，错了不会崩，
 * 只会悄悄骗用户——属于必须钉住的类型。
 */
class BookUpdateStoreTest {

    @Test
    fun `最新大于已知时给出差额`() {
        assertEquals(20, BookUpdateStore.computeDelta(latest = 120, known = 100))
        assertEquals(1, BookUpdateStore.computeDelta(latest = 1, known = 0))
    }

    @Test
    fun `相等表示没有更新`() {
        assertNull(BookUpdateStore.computeDelta(latest = 100, known = 100))
        assertNull(BookUpdateStore.computeDelta(latest = 0, known = 0))
    }

    @Test
    fun `已知更大时不返回负数`() {
        // 服务端章节变少（下架/重整）不该显示成"倒退了 5 章"
        assertNull(BookUpdateStore.computeDelta(latest = 95, known = 100))
    }

    @Test
    fun `缺任一侧数据时不下结论`() {
        assertNull(BookUpdateStore.computeDelta(latest = null, known = 100))
        assertNull(BookUpdateStore.computeDelta(latest = 120, known = null))
        assertNull(BookUpdateStore.computeDelta(latest = null, known = null))
    }
}
