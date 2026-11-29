package com.xiaoswz.reader.ui.annotation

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xiaoswz.reader.data.annotation.ANNOTATION_TYPE_HIGHLIGHT
import com.xiaoswz.reader.data.annotation.AnnotationRepository
import com.xiaoswz.reader.data.bookshelf.BookshelfRepository
import com.xiaoswz.reader.ui.components.AppTopBar
import com.xiaoswz.reader.ui.theme.GlassTokens
import com.xiaoswz.reader.ui.theme.MetaIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TYPE_BOOKMARK = "bookmark"

/**
 * 标注中心（0.20.6）：书签 / 划线 / 有笔记 三类，统一回看、跳转、改备注、删除、导出。
 *
 * 数据源是本地文件（AnnotationRepository.loadAll），因此离线可用；
 * 已删除的墓碑项（deleted=true）不展示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationCenterScreen(
    onBack: () -> Unit,
    onOpen: (bookId: String, chapterId: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var all by remember { mutableStateOf<List<AnnotationRepository.AnnoItem>>(emptyList()) }
    var titles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var filter by remember { mutableStateOf(0) }
    var reloadTick by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<AnnotationRepository.AnnoItem?>(null) }
    var noteDraft by remember { mutableStateOf("") }

    LaunchedEffect(reloadTick) {
        withContext(Dispatchers.IO) {
            all = AnnotationRepository.loadAll(context).filter { !it.entity.deleted }
            titles = BookshelfRepository(context.applicationContext)
                .observeAll().first().associate { it.slug to it.title }
        }
    }

    val shown = all
        .filter {
            when (filter) {
                1 -> it.entity.type == TYPE_BOOKMARK
                2 -> it.entity.type == ANNOTATION_TYPE_HIGHLIGHT && it.entity.note.isNullOrBlank()
                3 -> !it.entity.note.isNullOrBlank()
                else -> true
            }
        }
        .sortedByDescending { it.entity.updatedAt }

    fun buildMarkdown(): String = buildString {
        appendLine("# 冲浪阅读 · 我的标注")
        appendLine()
        shown.groupBy { it.bookId }.forEach { (bookId, list) ->
            appendLine("## ${titles[bookId] ?: bookId}")
            appendLine()
            list.forEach { item ->
                val e = item.entity
                val tag = when {
                    e.type == TYPE_BOOKMARK -> "书签"
                    e.note.isNullOrBlank() -> "划线"
                    else -> "笔记"
                }
                appendLine("- **[$tag]** ${e.quotedText?.replace("\n", " ") ?: "（无引用文本）"}")
                e.note?.takeIf { it.isNotBlank() }?.let { appendLine("  - 备注：$it") }
                appendLine("  - ${formatTime(e.updatedAt)}")
            }
            appendLine()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = buildMarkdown()
        scope.launch(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            }
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "标注中心",
                onBack = onBack,
                showLogo = false,
                actions = {
                    if (shown.isNotEmpty()) {
                        Icon(
                            imageVector = MetaIcons.Share,
                            contentDescription = "导出 Markdown",
                            tint = GlassTokens.Label,
                            modifier = Modifier
                                .clickable {
                                    exportLauncher.launch(
                                        "annotations-${SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())}.md",
                                    )
                                }
                                .padding(6.dp)
                                .size(24.dp),
                        )
                    }
                },
            )
        },
        containerColor = Color.Transparent,
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("全部", "书签", "划线", "有笔记").forEachIndexed { index, label ->
                    FilterPill(
                        text = label,
                        selected = filter == index,
                        onClick = { filter = index },
                    )
                }
            }

            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = MetaIcons.MenuBook,
                            contentDescription = null,
                            tint = GlassTokens.TertiaryLabel,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = when (filter) {
                                1 -> "还没有书签"
                                2 -> "还没有划线"
                                3 -> "还没有带备注的标注"
                                else -> "阅读时划线或加书签，会出现在这里"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = GlassTokens.SecondaryLabel,
                        )
                    }
                }
                return@Column
            }

            val grouped = shown.groupBy { it.bookId }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                grouped.forEach { (bookId, list) ->
                    item(key = "header-$bookId") {
                        Text(
                            text = titles[bookId] ?: bookId,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = GlassTokens.Label,
                            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                        )
                    }
                    items(list, key = { it.entity.clientId }) { item ->
                        AnnotationCard(
                            item = item,
                            onOpen = { onOpen(item.bookId, item.entity.chapterId) },
                            onEditNote = {
                                editing = item
                                noteDraft = item.entity.note.orEmpty()
                            },
                            onDelete = {
                                scope.launch(Dispatchers.IO) {
                                    AnnotationRepository.deleteOne(
                                        context, item.bookId, item.entity.clientId,
                                    )
                                    withContext(Dispatchers.Main) { reloadTick++ }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    editing?.let { item ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("编辑备注") },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("写下你的想法…") },
                    minLines = 3,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val note = noteDraft.trim().ifBlank { null }
                    scope.launch(Dispatchers.IO) {
                        AnnotationRepository.setNote(context, item.bookId, item.entity.clientId, note)
                        withContext(Dispatchers.Main) {
                            editing = null
                            reloadTick++
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun FilterPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(GlassTokens.RadiusPill))
            .background(if (selected) GlassTokens.Label else GlassTokens.GlassFillStrong)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else GlassTokens.SecondaryLabel,
        )
    }
}

@Composable
private fun AnnotationCard(
    item: AnnotationRepository.AnnoItem,
    onOpen: () -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit,
) {
    val e = item.entity
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.RadiusLG))
            .background(GlassTokens.GlassFillStrong)
            .clickable(onClick = onOpen)
            .padding(14.dp),
    ) {
        Text(
            text = e.quotedText?.takeIf { it.isNotBlank() }
                ?: if (e.type == TYPE_BOOKMARK) "书签 · ${e.chapterId}" else "（无引用文本）",
            style = MaterialTheme.typography.bodyLarge,
            color = GlassTokens.Label,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        e.note?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = GlassTokens.SecondaryLabel,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatTime(e.updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = GlassTokens.TertiaryLabel,
            )
            Spacer(Modifier.weight(1f))
            ActionText(if (e.note.isNullOrBlank()) "加备注" else "改备注", onEditNote)
            Spacer(Modifier.width(14.dp))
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
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    )
}

private fun formatTime(ts: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
