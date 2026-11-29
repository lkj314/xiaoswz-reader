package com.xiaoswz.reader.data.backup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 备份恢复的条目名校验（0.21.1）。
 *
 * zip 里的条目名由文件提供，`annotations/../../databases/x` 若被直接拼进 filesDir，
 * 就能写到应用私有目录之外（Zip Slip）。这类问题不会在正常备份里出现，
 * 所以只能靠用例守住——毕竟没人会手动测一个恶意压缩包。
 */
class BackupEntryNameTest {

    @Test
    fun `正常文件名放行`() {
        assertTrue(isSafeEntryName("book_123.json"))
        assertTrue(isSafeEntryName("annotations.json"))
        assertTrue(isSafeEntryName("中文书名.json"))
    }

    @Test
    fun `路径穿越被拒绝`() {
        assertFalse(isSafeEntryName("../book.json"))
        assertFalse(isSafeEntryName("a/../../b.json"))
        assertFalse(isSafeEntryName(".."))
        assertFalse(isSafeEntryName("..json"))  // 保守：含连续点一律拒绝
    }

    @Test
    fun `绝对路径与分隔符被拒绝`() {
        assertFalse(isSafeEntryName("/etc/passwd"))
        assertFalse(isSafeEntryName("sub/dir.json"))
        assertFalse(isSafeEntryName("sub\\dir.json"))
    }

    @Test
    fun `空名与单点被拒绝`() {
        assertFalse(isSafeEntryName(""))
        assertFalse(isSafeEntryName("."))
    }
}
