package com.xiaoswz.reader.ui.bookstore

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoswz.reader.data.api.BooklistSummary
import com.xiaoswz.reader.data.api.HomeAnnouncement
import com.xiaoswz.reader.data.api.LeaderboardEntry
import com.xiaoswz.reader.data.bookshelf.BookEntity
import com.xiaoswz.reader.data.bookshelf.BookUpdateStore
import com.xiaoswz.reader.data.model.BookDto
import com.xiaoswz.reader.ui.components.MetaCoverImage
import com.xiaoswz.reader.ui.components.SectionHeader
import com.xiaoswz.reader.ui.components.StatusPill
import com.xiaoswz.reader.ui.theme.GlassTokens
import com.xiaoswz.reader.ui.theme.MetaIcons
import java.util.Locale

/**
 * 首页分区组件（0.20.7 改版）。
 *
 * 排版原则：首屏给「继续阅读 + 追更」，把「发现自己想要的书」放在下方，
 * 所有分区都允许单独缺失（数据没到就整块收起），避免首页出现半截空壳。
 */

private val ScrimEnd = Color(0xFF0A1317)

// ══════════════════════════════════════════════════════════
//  继续阅读
// ══════════════════════════════════════════════════════════

@Composable
fun ContinueReadingSection(
    books: List<BookEntity>,
    onBookClick: (String) -> Unit,
    onOpenShelf: () -> Unit,
) {
    Column {
        SectionHeader(
            title = "继续阅读",
            actionLabel = if (books.size > 3) "书架" else null,
            onAction = onOpenShelf,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            lazyItems(items = books, key = { it.slug }) { book ->
                ContinueReadingCard(book = book, onClick = { onBookClick(book.slug) })
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(book: BookEntity, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(132.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(12.dp))
                .background(GlassTokens.GlassFillStrong),
        ) {
            MetaCoverImage(
                model = book.coverUrl,
                title = book.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, ScrimEnd.copy(alpha = 0.80f)),
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            ) {
                Text(
                    text = book.lastChapterTitle ?: "第 1 章",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    val pct = book.progressPercent.coerceIn(0, 100)
                    if (pct > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(pct / 100f)
                                .fillMaxHeight()
                                .background(Color.White),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = book.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = GlassTokens.Label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (book.progressPercent > 0) "已读 ${book.progressPercent}%" else "刚开始",
            style = MaterialTheme.typography.labelSmall,
            color = GlassTokens.SecondaryLabel,
        )
    }
}

/** 书架为空时的引导卡：不给空白页，直接指向书库 */
@Composable
fun StartReadingCard(onBrowseLibrary: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(GlassTokens.GlassFillStrong)
            .border(0.5.dp, GlassTokens.GlassBorder, RoundedCornerShape(16.dp))
            .padding(20.dp),
    ) {
        Text(
            text = "从第一本书开始",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = GlassTokens.Label,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "书库里有同一个宇宙的五部作品，挑一本开读，进度会自动记住",
            style = MaterialTheme.typography.bodySmall,
            color = GlassTokens.SecondaryLabel,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(GlassTokens.RadiusPill))
                .background(GlassTokens.SystemBlue)
                .clickable(onClick = onBrowseLibrary)
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text(
                text = "去书库",
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
            )
        }
    }
}

// ══════════════════════════════════════════════════════════
//  追更（本地书架 + 更新标记，零网络）
// ══════════════════════════════════════════════════════════

@Composable
fun FollowingSection(
    books: List<BookEntity>,
    onBookClick: (String) -> Unit,
    onOpenShelf: () -> Unit,
) {
    if (books.isEmpty()) return
    val updateCount = books.count { BookUpdateStore.getHasUpdate(it.slug) }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "追更",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = GlassTokens.Label,
            )
            if (updateCount > 0) {
                Spacer(Modifier.width(8.dp))
                StatusPill(
                    text = "$updateCount 本有更新",
                    containerColor = GlassTokens.SystemRed.copy(alpha = 0.10f),
                    contentColor = GlassTokens.SystemRed,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "书架",
                style = MaterialTheme.typography.bodyMedium,
                color = GlassTokens.SystemBlue,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenShelf)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        books.take(3).forEach { book ->
            FollowRow(book = book, onClick = { onBookClick(book.slug) })
        }
    }
}

@Composable
private fun FollowRow(book: BookEntity, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetaCoverImage(
            model = book.coverUrl,
            title = book.title,
            modifier = Modifier
                .width(38.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = GlassTokens.Label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = book.lastChapterTitle ?: "尚未开始阅读",
                style = MaterialTheme.typography.bodySmall,
                color = GlassTokens.SecondaryLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        val delta = BookUpdateStore.getDelta(book.slug)
        when {
            delta != null -> StatusPill(
                text = "+$delta 章",
                containerColor = GlassTokens.SystemRed.copy(alpha = 0.10f),
                contentColor = GlassTokens.SystemRed,
            )

            BookUpdateStore.getHasUpdate(book.slug) -> StatusPill(
                text = "有更新",
                containerColor = GlassTokens.SystemRed.copy(alpha = 0.10f),
                contentColor = GlassTokens.SystemRed,
            )

            book.status == "finished" -> Text(
                text = "已读完",
                style = MaterialTheme.typography.labelSmall,
                color = GlassTokens.TertiaryLabel,
            )

            book.progressPercent > 0 -> Text(
                text = "${book.progressPercent}%",
                style = MaterialTheme.typography.labelSmall,
                color = GlassTokens.SecondaryLabel,
            )

            else -> Text(
                text = "未开始",
                style = MaterialTheme.typography.labelSmall,
                color = GlassTokens.TertiaryLabel,
            )
        }
    }
}

// ══════════════════════════════════════════════════════════
//  公告
// ══════════════════════════════════════════════════════════

@Composable
fun AnnouncementBar(items: List<HomeAnnouncement>) {
    val first = items.firstOrNull() ?: return
    var open by remember { mutableStateOf<HomeAnnouncement?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(GlassTokens.SystemBlue.copy(alpha = 0.06f))
            .clickable { open = first }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(GlassTokens.SystemBlue),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = first.title,
            style = MaterialTheme.typography.bodyMedium,
            color = GlassTokens.Label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = MetaIcons.ArrowForward,
            contentDescription = null,
            tint = GlassTokens.SecondaryLabel,
            modifier = Modifier.size(14.dp),
        )
    }

    open?.let { ann ->
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(ann.title, color = GlassTokens.Label) },
            text = {
                Text(
                    text = ann.body?.takeIf { it.isNotBlank() } ?: "暂无更多内容",
                    color = GlassTokens.SecondaryLabel,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { open = null }) { Text("知道了") }
            },
        )
    }
}

// ══════════════════════════════════════════════════════════
//  本周主推（1 大 2 小拼贴）
// ══════════════════════════════════════════════════════════

@Composable
fun EditorialPicksSection(books: List<BookDto>, onBookClick: (String) -> Unit) {
    if (books.size < 3) return

    Column {
        SectionHeader(title = "本周主推")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PickCard(
                book = books[0],
                big = true,
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight(),
                onBookClick = onBookClick,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PickCard(
                    book = books[1],
                    big = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    onBookClick = onBookClick,
                )
                PickCard(
                    book = books[2],
                    big = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    onBookClick = onBookClick,
                )
            }
        }
    }
}

@Composable
private fun PickCard(
    book: BookDto,
    big: Boolean,
    modifier: Modifier = Modifier,
    onBookClick: (String) -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(GlassTokens.GlassFillStrong)
            .clickable { book.slug?.let(onBookClick) },
    ) {
        MetaCoverImage(
            model = book.coverImage,
            title = book.title.orEmpty(),
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, ScrimEnd.copy(alpha = 0.82f)),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(10.dp),
        ) {
            Text(
                text = book.title.orEmpty(),
                style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = if (big) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (big) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = book.displayAuthor,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ══════════════════════════════════════════════════════════
//  榜单（热度 / 月票 / 新书）
// ══════════════════════════════════════════════════════════

private data class RankRowData(
    val key: String,
    val slug: String?,
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val metric: String,
)

@Composable
fun RankBoardSection(
    popularity: List<LeaderboardEntry>,
    monthly: List<LeaderboardEntry>,
    latest: List<BookDto>,
    onBookClick: (String) -> Unit,
    onViewAll: () -> Unit,
) {
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("热度", "月票", "新书")

    val rows: List<RankRowData> = when (tab) {
        0 -> popularity.map {
            RankRowData(
                key = "${it.bookSourceId}:${it.bookId}",
                slug = it.bookId,
                title = it.title ?: "未知作品",
                subtitle = "",
                coverUrl = it.coverUrl ?: it.coverDataUri,
                metric = "热度 ${formatCount(it.metric)}",
            )
        }

        1 -> monthly.map {
            RankRowData(
                key = "${it.bookSourceId}:${it.bookId}",
                slug = it.bookId,
                title = it.title ?: "未知作品",
                subtitle = "",
                coverUrl = it.coverUrl ?: it.coverDataUri,
                metric = "${formatCount(it.metric)} 票",
            )
        }

        else -> latest.map {
            RankRowData(
                key = it.slug ?: it.id ?: it.title.orEmpty(),
                slug = it.slug,
                title = it.title ?: "未知作品",
                subtitle = it.displayAuthor,
                coverUrl = it.coverImage,
                metric = (it.chapterCount ?: 0).let { n -> if (n > 0) "$n 章" else "新书" },
            )
        }
    }

    Column {
        SectionHeader(title = "榜单", actionLabel = "完整榜单", onAction = onViewAll)
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            tabs.forEachIndexed { index, label ->
                val selected = index == tab
                Column(
                    modifier = Modifier
                        .clickable { tab = index }
                        .padding(bottom = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        color = if (selected) GlassTokens.Label else GlassTokens.TertiaryLabel,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(16.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(if (selected) GlassTokens.SystemBlue else Color.Transparent),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (rows.isEmpty()) {
            Text(
                text = "榜单暂无数据（后端未连接或书库为空）",
                style = MaterialTheme.typography.bodySmall,
                color = GlassTokens.TertiaryLabel,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        } else {
            rows.take(5).forEachIndexed { index, row ->
                RankRowView(rank = index + 1, row = row, onBookClick = onBookClick)
            }
        }
    }
}

@Composable
private fun RankRowView(rank: Int, row: RankRowData, onBookClick: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { row.slug?.let(onBookClick) }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (rank <= 3) GlassTokens.SystemBlue else GlassTokens.TertiaryLabel,
            modifier = Modifier.width(20.dp),
        )
        MetaCoverImage(
            model = row.coverUrl,
            title = row.title,
            modifier = Modifier
                .width(34.dp)
                .height(46.dp)
                .clip(RoundedCornerShape(6.dp)),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                color = GlassTokens.Label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.subtitle.isNotBlank()) {
                Text(
                    text = row.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = GlassTokens.SecondaryLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = row.metric,
            style = MaterialTheme.typography.labelSmall,
            color = GlassTokens.SecondaryLabel,
        )
    }
}

// ══════════════════════════════════════════════════════════
//  精选书单
// ══════════════════════════════════════════════════════════

@Composable
fun BooklistsSection(
    items: List<BooklistSummary>,
    onBooklistClick: (String) -> Unit,
) {
    if (items.isEmpty()) return

    Column {
        SectionHeader(title = "精选书单")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            lazyItems(items = items, key = { it.id }) { bl ->
                BooklistCard(bl = bl, onClick = { onBooklistClick(bl.id) })
            }
        }
    }
}

@Composable
private fun BooklistCard(bl: BooklistSummary, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(150.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(GlassTokens.GlassFillStrong)
            .border(0.5.dp, GlassTokens.GlassBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        MetaCoverImage(
            model = bl.coverUrl,
            title = bl.title,
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = bl.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = GlassTokens.Label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${bl.itemCount} 本 · ${bl.collectCount} 收藏",
            style = MaterialTheme.typography.labelSmall,
            color = GlassTokens.SecondaryLabel,
            maxLines = 1,
        )
    }
}

// ══════════════════════════════════════════════════════════
//  书库入口
// ══════════════════════════════════════════════════════════

@Composable
fun LibraryEntryCard(onBrowseLibrary: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(GlassTokens.GlassFillStrong)
            .border(0.5.dp, GlassTokens.GlassBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onBrowseLibrary)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "浏览全部书库",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = GlassTokens.Label,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "热榜 · 月票榜 · 分区浏览 · 搜索",
                style = MaterialTheme.typography.bodySmall,
                color = GlassTokens.SecondaryLabel,
            )
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(GlassTokens.SystemBlue.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = MetaIcons.ArrowForward,
                contentDescription = "进入书库",
                tint = GlassTokens.SystemBlue,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

// ══════════════════════════════════════════════════════════
//  工具
// ══════════════════════════════════════════════════════════

private fun formatCount(value: Double): String = when {
    value >= 10000 -> String.format(Locale.CHINA, "%.1f 万", value / 10000)
    value >= 100 -> String.format(Locale.CHINA, "%.0f", value)
    value >= 1 -> String.format(Locale.CHINA, "%.1f", value)
    else -> "0"
}
