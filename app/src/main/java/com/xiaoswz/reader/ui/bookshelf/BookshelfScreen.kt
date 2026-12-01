package com.xiaoswz.reader.ui.bookshelf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xiaoswz.reader.data.bookshelf.BookEntity
import com.xiaoswz.reader.data.bookshelf.BookUpdateStore
import com.xiaoswz.reader.data.bookshelf.BookshelfRepository
import com.xiaoswz.reader.ui.components.AppTopBar
import com.xiaoswz.reader.ui.components.EmptyState
import com.xiaoswz.reader.ui.shelf.ShelfBook
import com.xiaoswz.reader.ui.shelf.ShelfBookRow
import com.xiaoswz.reader.ui.theme.GlassTokens
import com.xiaoswz.reader.ui.theme.MetaIcons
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

    // 书架焦点（由 ShelfBookRow 逐帧上报）与「上一本/下一本」指令
    var focusIndex by remember { mutableStateOf(0) }
    var stepCommand by remember { mutableStateOf(0) }
    var stepDirection by remember { mutableStateOf(0) }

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

                // 书架舞台：ShelfBookRow 内部按「固定高度书柜」垂直居中（rowHeight ≈ 440dp），
                // 这里用 weight(1f) 把筛选条与底部信息条之间的空间全给它，
                // 于是书落在页面中央，而不是被推到屏幕最下面。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        // 极矮视口里书架会上下溢出，裁掉而不是画到筛选条与书名条上
                        .clipToBounds(),
                ) {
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
                        onFocusChange = { focusIndex = it },
                        stepCommand = stepCommand,
                        stepDirection = stepDirection,
                    )
                }

                // ── 书架下方的配套区（原版也是这套结构：书柜 → 书名条 → 页码行）──
                val focused = sorted.getOrNull(
                    focusIndex.coerceIn(0, (sorted.size - 1).coerceAtLeast(0)),
                )
                focused?.let { book ->
                    ShelfCaption(
                        book = book,
                        onOpen = {
                            BookUpdateStore.clearUpdate(book.slug)
                            onOpenDetail(book.slug)
                        },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "拖动浏览 · 点选中的书进详情 · 长按管理",
                        style = MaterialTheme.typography.labelSmall,
                        color = GlassTokens.TertiaryLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = {
                            stepDirection = -1
                            stepCommand++
                        },
                        enabled = focusIndex > 0,
                    ) {
                        Icon(
                            MetaIcons.NavigateBefore,
                            contentDescription = "上一本",
                            tint = if (focusIndex > 0) {
                                GlassTokens.SecondaryLabel
                            } else {
                                GlassTokens.QuaternaryLabel
                            },
                        )
                    }
                    Text(
                        "${(focusIndex + 1).toString().padStart(2, '0')} / " +
                            sorted.size.toString().padStart(2, '0'),
                        style = MaterialTheme.typography.labelMedium,
                        color = GlassTokens.SecondaryLabel,
                    )
                    IconButton(
                        onClick = {
                            stepDirection = 1
                            stepCommand++
                        },
                        enabled = focusIndex < sorted.size - 1,
                    ) {
                        Icon(
                            MetaIcons.NavigateNext,
                            contentDescription = "下一本",
                            tint = if (focusIndex < sorted.size - 1) {
                                GlassTokens.SecondaryLabel
                            } else {
                                GlassTokens.QuaternaryLabel
                            },
                        )
                    }
                }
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

/**
 * 书架下方的书名条（对应原版书架「书柜 → 书名/作者 → 页码」的中间一层）。
 *
 * 原版并不是只有一个孤立的 3D 书架：书柜下面紧接着当前选中的那本书的信息，
 * 点它就能打开。少了这一层，书架会像悬在页面中间的一块装饰。
 */
@Composable
private fun ShelfCaption(book: BookEntity, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(GlassTokens.GlassFill)
            .border(1.dp, GlassTokens.GlassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                book.title,
                style = MaterialTheme.typography.titleMedium,
                color = GlassTokens.Label,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${book.author?.takeIf { it.isNotBlank() } ?: "佚名"} · " +
                    "${statusLabel(book.status)} · 已读 ${book.progressPercent}%",
                style = MaterialTheme.typography.bodySmall,
                color = GlassTokens.SecondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            MetaIcons.ArrowForward,
            contentDescription = null,
            tint = GlassTokens.TertiaryLabel,
        )
    }
}

private fun statusLabel(status: String): String = when (status) {
    "finished" -> "已读完"
    "plan" -> "想读"
    else -> "在读"
}
