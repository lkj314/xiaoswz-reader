package com.xiaoswz.reader.ui.me

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xiaoswz.reader.data.backup.BackupManager
import com.xiaoswz.reader.data.bookshelf.BookEntity
import com.xiaoswz.reader.data.bookshelf.BookshelfRepository
import com.xiaoswz.reader.data.localbook.LocalBookStore
import com.xiaoswz.reader.ui.components.AppTopBar
import com.xiaoswz.reader.ui.theme.GlassTokens
import com.xiaoswz.reader.ui.theme.MetaIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 「我的」聚合页（0.20.6）：底栏收敛后的一级入口。
 *
 * 原来散在底栏的书单/工坊/设置，以及新增的标注中心/下载中心/本地导入/备份，
 * 全部在这里二级可达（≤2 次点击）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeScreen(
    onOpenUserCenter: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAnnotations: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenOfflineLibrary: () -> Unit,
    onOpenShelfLab: () -> Unit,
    onOpenBooklists: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReader: (slug: String, chapterId: String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }

    val txtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            busy = "正在导入…"
            val result = withContext(Dispatchers.IO) { LocalBookStore.importFile(context, uri) }
            result.onSuccess { bookId ->
                val detail = withContext(Dispatchers.IO) { LocalBookStore.getDetail(context, bookId) }
                val first = detail?.chapters?.firstOrNull()
                if (detail != null && first?.id != null) {
                    val now = System.currentTimeMillis()
                    BookshelfRepository(context.applicationContext).add(
                        BookEntity(
                            slug = bookId,
                            title = detail.name ?: "本地书籍",
                            author = detail.author,
                            coverUrl = null,
                            firstChapterId = first.id,
                            lastChapterId = null,
                            lastChapterTitle = null,
                            status = "reading",
                            progressPercent = 0,
                            addedAt = now,
                            lastReadAt = now,
                        ),
                    )
                    busy = null
                    Toast.makeText(
                        context,
                        "已导入《${detail.name}》，共 ${detail.chapters?.size ?: 0} 章",
                        Toast.LENGTH_LONG,
                    ).show()
                    onOpenReader(bookId, first.id)
                } else {
                    busy = null
                    Toast.makeText(context, "导入失败：目录为空", Toast.LENGTH_LONG).show()
                }
            }.onFailure { e ->
                busy = null
                Toast.makeText(context, "导入失败：${e.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            busy = "正在导出备份…"
            val r = BackupManager.export(context, uri)
            busy = null
            r.onSuccess {
                Toast.makeText(
                    context,
                    "备份完成：${it.books} 本书 / ${it.annotations} 份标注",
                    Toast.LENGTH_LONG,
                ).show()
            }.onFailure {
                Toast.makeText(context, "导出失败：${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            busy = "正在恢复备份…"
            val r = BackupManager.import(context, uri)
            busy = null
            r.onSuccess {
                Toast.makeText(
                    context,
                    "恢复完成：${it.books} 本书 / ${it.annotations} 份标注",
                    Toast.LENGTH_LONG,
                ).show()
            }.onFailure {
                Toast.makeText(context, "恢复失败：${it.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        topBar = { AppTopBar(title = "我的", showLogo = false) },
        containerColor = Color.Transparent,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { AccountCard(onClick = onOpenUserCenter) }

                item { SectionLabel("阅读") }
                item {
                    MenuGroup {
                        MenuItem(MetaIcons.EmojiEvents, "阅读成就", "打卡、等级与徽章", onOpenStats)
                        MenuItem(MetaIcons.Search, "标注中心", "书签 / 划线 / 笔记，可导出", onOpenAnnotations)
                        MenuItem(MetaIcons.Storage, "下载中心", "离线任务、占用与清理", onOpenDownloads)
                    }
                }

                item { SectionLabel("内容") }
                item {
                    MenuGroup {
                        MenuItem(MetaIcons.PlaylistAdd, "我的书单", null, onOpenBooklists)
                        MenuItem(MetaIcons.Extension, "创意工坊", "插件广场与已安装", onOpenPlugins)
                    }
                }

                item { SectionLabel("本地与备份") }
                item {
                    MenuGroup {
                        MenuItem(
                            icon = MetaIcons.MenuBook,
                            title = "立体书架（样张）",
                            subtitle = "3D 书脊展示效果预览",
                            onClick = onOpenShelfLab,
                        )
                        MenuItem(
                            icon = MetaIcons.Storage,
                            title = "离线书库",
                            subtitle = "整库下载到本机，之后阅读零请求",
                            onClick = onOpenOfflineLibrary,
                        )
                        MenuItem(
                            icon = MetaIcons.Add,
                            title = "导入本地书籍",
                            subtitle = "支持 TXT / EPUB，自动分章",
                            onClick = {
                                txtLauncher.launch(
                                    arrayOf(
                                        "text/plain",
                                        "text/*",
                                        "application/epub+zip",
                                        "application/octet-stream",
                                    ),
                                )
                            },
                        )
                        MenuItem(
                            icon = MetaIcons.Share,
                            title = "导出备份",
                            subtitle = "书架 + 标注 + 阅读设置（zip）",
                            onClick = {
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                                backupExportLauncher.launch("surf-reader-backup-$stamp.zip")
                            },
                        )
                        MenuItem(
                            icon = MetaIcons.Create,
                            title = "从备份恢复",
                            subtitle = "合并到当前书架与标注",
                            onClick = {
                                backupImportLauncher.launch(
                                    arrayOf("application/zip", "application/octet-stream"),
                                )
                            },
                        )
                    }
                }

                item { SectionLabel("其他") }
                item {
                    MenuGroup {
                        MenuItem(MetaIcons.Settings, "设置", "主题、更新、预读与关于", onOpenSettings)
                    }
                }
            }

            busy?.let {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(GlassTokens.RadiusLG))
                            .background(GlassTokens.GlassFillStrong)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = GlassTokens.SystemBlue,
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = GlassTokens.Label)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountCard(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.RadiusXL))
            .background(GlassTokens.GlassFillStrong)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(52.dp).clip(CircleShape).background(GlassTokens.GroupedBackground),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MetaIcons.AccountCircle,
                contentDescription = null,
                tint = GlassTokens.SecondaryLabel,
                modifier = Modifier.size(32.dp),
            )
        }
        Spacer(Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "账号与同步",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = GlassTokens.Label,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "登录后可跨设备同步书架、进度与标注",
                style = MaterialTheme.typography.bodySmall,
                color = GlassTokens.SecondaryLabel,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = GlassTokens.SecondaryLabel,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
private fun MenuGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.RadiusXL))
            .background(GlassTokens.GlassFillStrong),
    ) { content() }
}

@Composable
private fun MenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = GlassTokens.Label,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.size(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = GlassTokens.Label)
            subtitle?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = GlassTokens.SecondaryLabel)
            }
        }
        Icon(
            MetaIcons.NavigateNext,
            contentDescription = null,
            tint = GlassTokens.TertiaryLabel,
            modifier = Modifier.size(18.dp),
        )
    }
}
