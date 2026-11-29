package com.xiaoswz.reader.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xiaoswz.reader.data.BookRepository
import com.xiaoswz.reader.data.api.ApiClient
import com.xiaoswz.reader.data.cache.ChapterCacheManager
import com.xiaoswz.reader.data.download.DownloadManager
import com.xiaoswz.reader.ui.components.AppTopBar
import com.xiaoswz.reader.ui.components.MetaCoverImage
import com.xiaoswz.reader.ui.theme.GlassTokens
import com.xiaoswz.reader.ui.theme.MetaIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 下载中心（0.20.6）：任务列表 / 进度 / 暂停继续 / 按书删除 / 占用统计 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadCenterScreen(
    onBack: () -> Unit,
    onOpenBook: (slug: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val records by DownloadManager.records.collectAsState()

    var totalBytes by remember { mutableStateOf(0L) }
    var sizeBySlug by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var deleting by remember { mutableStateOf<DownloadManager.Record?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { DownloadManager.ensureLoaded() }

    LaunchedEffect(records, tick) {
        withContext(Dispatchers.IO) {
            totalBytes = ChapterCacheManager.sizeBytesSuspend()
            sizeBySlug = records.associate { it.slug to DownloadManager.bytesOf(it) }
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "下载中心",
                onBack = onBack,
                showLogo = false,
                actions = {
                    Icon(
                        imageVector = MetaIcons.Delete,
                        contentDescription = "清空全部缓存",
                        tint = GlassTokens.Label,
                        modifier = Modifier
                            .clickable { confirmClearAll = true }
                            .padding(6.dp)
                            .size(24.dp),
                    )
                },
            )
        },
        containerColor = Color.Transparent,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Text(
                text = "离线缓存占用 ${formatBytes(totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = GlassTokens.SecondaryLabel,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            message?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassTokens.SystemBlue,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            if (records.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            MetaIcons.Storage,
                            contentDescription = null,
                            tint = GlassTokens.TertiaryLabel,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "还没有离线下载的书",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassTokens.SecondaryLabel,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "书籍详情页「离线缓存」可整本下载",
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassTokens.TertiaryLabel,
                        )
                    }
                }
                return@Column
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(records.sortedByDescending { it.updatedAt }, key = { it.slug }) { rec ->
                    DownloadRow(
                        rec = rec,
                        sizeBytes = sizeBySlug[rec.slug] ?: 0L,
                        onOpen = { if (rec.status == DownloadManager.STATUS_DONE) onOpenBook(rec.slug) },
                        onPause = { DownloadManager.pause(rec.slug) },
                        onResume = {
                            scope.launch {
                                message = "正在恢复下载…"
                                val detail = withContext(Dispatchers.IO) {
                                    runCatching { ApiClient.api.getBookDetail(bookId = rec.slug) }.getOrNull()
                                }
                                val chapters = detail?.chapters.orEmpty()
                                if (chapters.isEmpty()) {
                                    message = "目录拉取失败，请联网后重试"
                                } else {
                                    DownloadManager.start(
                                        slug = rec.slug,
                                        title = rec.title,
                                        coverUrl = rec.coverUrl,
                                        chapters = chapters,
                                        repository = BookRepository(),
                                    )
                                    message = null
                                }
                            }
                        },
                        onDelete = { deleting = rec },
                    )
                }
            }
        }
    }

    deleting?.let { rec ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除本书缓存？") },
            text = { Text("将删除《${rec.title}》的 ${rec.chapterIds.size} 章离线内容，书架与阅读进度不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    DownloadManager.delete(rec.slug)
                    deleting = null
                    tick++
                }) { Text("删除", color = GlassTokens.Rose) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("清空全部离线缓存？") },
            text = { Text("将删除所有已下载章节（约 ${formatBytes(totalBytes)}），下载记录清空，书架与标注不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { ChapterCacheManager.clearSuspend() }
                        confirmClearAll = false
                        tick++
                        message = "已清空离线缓存"
                    }
                }) { Text("清空", color = GlassTokens.Rose) }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun DownloadRow(
    rec: DownloadManager.Record,
    sizeBytes: Long,
    onOpen: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.RadiusLG))
            .background(GlassTokens.GlassFillStrong)
            .clickable(onClick = onOpen)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MetaCoverImage(
                model = rec.coverUrl,
                title = rec.title,
                modifier = Modifier
                    .size(width = 44.dp, height = 60.dp)
                    .clip(RoundedCornerShape(GlassTokens.RadiusMD)),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rec.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = GlassTokens.Label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = statusText(rec, sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = when (rec.status) {
                        DownloadManager.STATUS_FAILED -> GlassTokens.Rose
                        DownloadManager.STATUS_DONE -> GlassTokens.Mint
                        else -> GlassTokens.SecondaryLabel
                    },
                )
            }
        }

        if (rec.status == DownloadManager.STATUS_RUNNING || rec.status == DownloadManager.STATUS_PAUSED) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { rec.progress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = GlassTokens.SystemBlue,
                trackColor = GlassTokens.GroupedBackground,
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            when (rec.status) {
                DownloadManager.STATUS_RUNNING -> ActionText("暂停", onPause)
                else -> ActionText("继续", onResume)
            }
            Spacer(Modifier.width(16.dp))
            ActionText("删除", onDelete, danger = true)
        }
    }
}

@Composable
private fun ActionText(text: String, onClick: () -> Unit, danger: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (danger) GlassTokens.Rose else GlassTokens.SystemBlue,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}

private fun statusText(rec: DownloadManager.Record, sizeBytes: Long): String = when (rec.status) {
    DownloadManager.STATUS_RUNNING -> "下载中 ${rec.done}/${rec.total} · ${formatBytes(sizeBytes)}"
    DownloadManager.STATUS_DONE -> "已下载 ${rec.total} 章 · ${formatBytes(sizeBytes)}"
    DownloadManager.STATUS_PAUSED -> "已暂停 ${rec.done}/${rec.total} · ${formatBytes(sizeBytes)}"
    else -> "下载失败 ${rec.done}/${rec.total}，可点继续重试"
}

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0 -> "0 B"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format("%.0f KB", bytes / 1024f)
    bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024f * 1024f))
    else -> String.format("%.2f GB", bytes / (1024f * 1024f * 1024f))
}
