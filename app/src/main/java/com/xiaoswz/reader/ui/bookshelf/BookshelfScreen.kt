package com.xiaoswz.reader.ui.bookshelf

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xiaoswz.reader.data.bookshelf.BookEntity
import com.xiaoswz.reader.data.bookshelf.BookUpdateStore
import com.xiaoswz.reader.data.bookshelf.BookshelfRepository
import com.xiaoswz.reader.ui.components.AppTopBar
import com.xiaoswz.reader.ui.components.EmptyState
import com.xiaoswz.reader.ui.shelf.ShelfBook
import com.xiaoswz.reader.ui.shelf.ShelfBookRow
import com.xiaoswz.reader.ui.theme.GlassTokens
import kotlinx.coroutines.launch

/**
 * 我的书架（0.23.0 立体书架版）。
 *
 * 交互约定：
 *   · 左右拖动 —— 在书墙里滑动，松手吸附到最近一本；
 *   · 点非焦点书 —— 先移到它；
 *   · 点焦点书 —— 进详情页；
 *   · 长按 —— 继续阅读 / 查看详情 / 改状态 / 移出书架。
 *
 * 原来的封面网格（Hero 大卡 + 三列）已移除，筛选条保留。
 */
@Composable
fun BookshelfScreen(
    onBookClick: (slug: String, chapterId: String) -> Unit,
    onOpenDetail: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { BookshelfRepository(context.applicationContext) }
    val books by repo.observeAll().collectAsState(initial = emptyList())

    var filter by remember { mutableStateOf("all") }
    var statusTarget by remember { mutableStateOf<BookEntity?>(null) }

    val shown = if (filter == "all") books else books.filter { it.status == filter }
    val sorted = shown.sortedByDescending { it.lastReadAt }

    Scaffold(
        topBar = { AppTopBar(title = "我的书架", showLogo = true) },
        containerColor = Color.Transparent,
    ) { padding ->
        when {
            books.isEmpty() -> Box(Modifier.padding(padding).fillMaxSize()) {
                EmptyState(
                    title = "书架还是空的",
                    subtitle = "去书城收藏喜欢的书籍吧",
                    modifier = Modifier.fillMaxSize(),
                )
            }

            sorted.isEmpty() -> Box(Modifier.padding(padding).fillMaxSize()) {
                EmptyState(
                    title = "这个分类还没有书",
                    subtitle = "换个筛选条件看看",
                    modifier = Modifier.fillMaxSize(),
                )
            }

            else -> Column(Modifier.padding(padding).fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("all" to "全部", "reading" to "在读", "finished" to "读完", "plan" to "想读")
                        .forEach { (value, label) ->
                            FilterChip(
                                selected = filter == value,
                                onClick = { filter = value },
                                label = { Text(label) },
                            )
                        }
                }

                ShelfBookRow(
                    books = sorted.map { it.toShelfBook() },
                    onOpenDetail = { slug ->
                        // 旧书架在打开书籍时会清掉「有更新」标记，新书架当时漏了这一步
                        BookUpdateStore.clearUpdate(slug)
                        onOpenDetail(slug)
                    },
                    onLongPress = { shelfBook ->
                        statusTarget = books.firstOrNull { it.slug == shelfBook.slug }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                Text(
                    "拖动浏览 · 点选中的书进详情 · 长按管理",
                    style = MaterialTheme.typography.labelSmall,
                    color = GlassTokens.TertiaryLabel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }

    statusTarget?.let { book ->
        AlertDialog(
            onDismissRequest = { statusTarget = null },
            confirmButton = {},
            title = { Text("《${book.title}》", color = GlassTokens.Label) },
            text = {
                Column {
                    TextButton(onClick = {
                        statusTarget = null
                        val target = book.lastChapterId ?: book.firstChapterId
                        if (target != null) {
                            BookUpdateStore.clearUpdate(book.slug)
                            onBookClick(book.slug, target)
                        }
                    }) { Text("继续阅读") }

                    TextButton(onClick = {
                        statusTarget = null
                        onOpenDetail(book.slug)
                    }) { Text("查看详情") }

                    listOf("reading" to "标记在读", "finished" to "标记读完", "plan" to "标记想读")
                        .forEach { (value, label) ->
                            TextButton(onClick = {
                                statusTarget = null
                                scope.launch { repo.setStatus(book.slug, value) }
                            }) { Text(label) }
                        }

                    TextButton(onClick = {
                        statusTarget = null
                        scope.launch { repo.remove(book.slug) }
                    }) { Text("移出书架", color = MaterialTheme.colorScheme.error) }
                }
            },
            containerColor = GlassTokens.GroupedBackground,
        )
    }
}

/**
 * 书架条目映射。
 * data: 封面也照常传下去（ShelfBookRow 内部自行解码），不用在这里过滤——
 * 过滤会把"有封面"的书变成纯色，观感反而退化。
 */
private fun BookEntity.toShelfBook(): ShelfBook = ShelfBook(
    slug = slug,
    title = title,
    author = author,
    coverUrl = coverUrl,
    progress = progressPercent,
    hasUpdate = BookUpdateStore.getHasUpdate(slug),
)
