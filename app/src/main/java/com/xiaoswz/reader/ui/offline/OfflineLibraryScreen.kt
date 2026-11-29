package com.xiaoswz.reader.ui.offline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xiaoswz.reader.data.BookRepository
import com.xiaoswz.reader.data.offline.OfflineBookStat
import com.xiaoswz.reader.data.offline.OfflineLibraryManager
import com.xiaoswz.reader.ui.components.AppTopBar
import com.xiaoswz.reader.ui.components.whaleGlassCard
import com.xiaoswz.reader.ui.theme.GlassTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 离线书库（0.22.3）。
 *
 * 设计意图：书源按月更新、全书库只有 5 本 2,655 章，与其每次翻章都去唤醒数据库，
 * 不如整库搬到手机——同步一次，之后阅读全程零请求。
 *
 * 这里刻意不做「自动后台同步」：书源是按计算时长计费的，偷偷联网同步会把
 * 省下来的额度又烧回去。全部由用户手动触发，并给出「数据截至」的明确时间。
 */
@Composable
fun OfflineLibraryScreen(
    onBack: () -> Unit,
    onOpenBook: (slug: String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { BookRepository() }

    var loading by remember { mutableStateOf(true) }
    var stats by remember { mutableStateOf<List<OfflineBookStat>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var progressText by remember { mutableStateOf("") }
    var lastSynced by remember { mutableStateOf(OfflineLibraryManager.lastSyncedAt(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        val books = withContext(Dispatchers.IO) { OfflineLibraryManager.loadBooks(repo) }
        val list = books.mapNotNull { withContext(Dispatchers.IO) { OfflineLibraryManager.statsOf(repo, it) } }
        stats = list
        lastSynced = OfflineLibraryManager.lastSyncedAt(context)
        loading = false
    }

    LaunchedEffect(Unit) { reload() }

    val cachedChapters = stats.sumOf { it.cachedChapters }
    val totalChapters = stats.sumOf { it.totalChapters }
    val totalBytes = stats.sumOf { it.bytes }

    fun downloadAll() {
        if (busy) return
        scope.launch {
            busy = true
            message = null
            var index = 0
            for (stat in stats) {
                index++
                progressText = "正在同步《${stat.title}》（$index/${stats.size}）"
                runCatching {
                    OfflineLibraryManager.download(repo, stat) { done, total ->
                        progressText = "《${stat.title}》$done/$total"
                    }
                }
            }
            OfflineLibraryManager.markSynced(context)
            progressText = ""
            busy = false
            message = "同步完成：全库 $totalChapters 章已就绪"
            reload()
        }
    }

    Scaffold(
        topBar = { AppTopBar(title = "离线书库", onBack = onBack, showLogo = false) },
        containerColor = Color.Transparent,
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().whaleGlassCard(),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "整库离线",
                            style = MaterialTheme.typography.titleMedium,
                            color = GlassTokens.Label,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "全库 $totalChapters 章 · 已缓存 $cachedChapters 章 · 占用 ${formatSize(totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassTokens.SecondaryLabel,
                        )
                        Text(
                            "数据截至：" + if (lastSynced > 0L) formatTime(lastSynced) else "从未同步",
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassTokens.SecondaryLabel,
                        )
                        if (busy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                progressText,
                                style = MaterialTheme.typography.bodySmall,
                                color = GlassTokens.SystemBlue,
                            )
                        } else {
                            OutlinedButton(onClick = { downloadAll() }, modifier = Modifier.fillMaxWidth()) {
                                Text("一键同步全库（建议每月一次）")
                            }
                        }
                        message?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = GlassTokens.SystemBlue,
                            )
                        }
                        Text(
                            "同步只需一次联网；之后阅读、翻章、听书都走本机，不再请求书源。" +
                                "同步过程中请留在本页（离开会中断，已下载的章节会保留）。",
                            style = MaterialTheme.typography.bodySmall,
                            color = GlassTokens.TertiaryLabel,
                        )
                    }
                }
            }

            if (loading) {
                item {
                    Text(
                        "正在统计…",
                        style = MaterialTheme.typography.bodySmall,
                        color = GlassTokens.SecondaryLabel,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }

            items(stats, key = { it.slug }) { stat ->
                Card(
                    modifier = Modifier.fillMaxWidth().whaleGlassCard(),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stat.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = GlassTokens.Label,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${stat.cachedChapters}/${stat.totalChapters} 章（${stat.percent}%）· ${formatSize(stat.bytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (stat.isComplete) GlassTokens.SystemBlue else GlassTokens.SecondaryLabel,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(onClick = { onOpenBook(stat.slug) }) { Text("打开") }
                            TextButton(
                                enabled = !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        progressText = "正在同步《${stat.title}》"
                                        runCatching {
                                            OfflineLibraryManager.download(repo, stat) { done, total ->
                                                progressText = "《${stat.title}》$done/$total"
                                            }
                                        }
                                        OfflineLibraryManager.markSynced(context)
                                        progressText = ""
                                        busy = false
                                        reload()
                                    }
                                },
                            ) { Text(if (stat.isComplete) "重新同步" else "下载剩余") }
                            TextButton(
                                enabled = !busy && stat.cachedChapters > 0,
                                onClick = {
                                    scope.launch {
                                        OfflineLibraryManager.delete(stat)
                                        reload()
                                    }
                                },
                            ) { Text("删除离线") }
                        }
                    }
                }
            }

            item {
                Text(
                    "离线正文走的是本地章节缓存（7 天新鲜期、总量上限 300MB，超限自动淘汰最久未读）。" +
                        "「删除离线」只清本机文件，不影响书架与阅读进度。",
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassTokens.TertiaryLabel,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatTime(ts: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(ts))
