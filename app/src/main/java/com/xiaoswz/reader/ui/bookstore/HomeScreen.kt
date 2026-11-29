package com.xiaoswz.reader.ui.bookstore

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xiaoswz.reader.BuildConfig
import com.xiaoswz.reader.data.bookshelf.BookEntity
import com.xiaoswz.reader.data.bookshelf.BookUpdateStore
import com.xiaoswz.reader.data.bookshelf.BookshelfRepository
import com.xiaoswz.reader.data.settings.ReaderSettingsRepository
import com.xiaoswz.reader.data.update.UpdateManager
import com.xiaoswz.reader.ui.components.AppTopBar
import com.xiaoswz.reader.ui.theme.GlassTokens
import com.xiaoswz.reader.ui.theme.MetaIcons
import com.xiaoswz.reader.ui.update.UpdateDialog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val KEY_LAST_FAIL_TOAST = "last_fail_toast_at"
private const val FAIL_TOAST_INTERVAL_MS = 24L * 60 * 60 * 1000

/**
 * 首页（0.20.7 重排）。
 *
 * 排布逻辑：先回答「我该继续读哪本 / 我的书更新了吗」，再回答「有什么新书可看」。
 *   继续阅读（横滑）→ 追更（本地书架 + 更新标记）→ 公告 → 本周主推拼贴 →
 *   榜单 Tabs（热度/月票/新书）→ 精选书单 → 书库入口
 *
 * 与旧版的差别：删掉了纯装饰的欢迎 Hero 卡与自动轮播（首屏曾被装饰吃掉约 450dp），
 * 运营位改用后端 /api/home 的公告与精选书单，浏览量数据全部带缓存兜底。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun HomeScreen(
    onBookClick: (String) -> Unit,
    onBrowseLibrary: () -> Unit,
    onOpenShelf: () -> Unit = {},
    onBooklistClick: (String) -> Unit = {},
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val appCtx = context.applicationContext
    val scope = rememberCoroutineScope()

    // ── 本地书架（继续阅读 / 追更的数据源，零网络）──
    val bookshelfRepo = remember { BookshelfRepository(appCtx) }
    val shelfBooks by bookshelfRepo.observeAll().collectAsState(initial = emptyList())

    // 从详情页返回时「有更新」标记可能刚写入，回到前台重算一次
    var resumeTick by remember { mutableStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readingBooks = remember(shelfBooks, resumeTick) {
        shelfBooks
            .filter { it.lastChapterId != null }
            .sortedByDescending { it.lastReadAt }
    }
    val continueBooks = remember(readingBooks) { readingBooks.take(8) }
    val followBooks = remember(readingBooks, resumeTick) {
        readingBooks.sortedWith(
            compareByDescending<BookEntity> { BookUpdateStore.getHasUpdate(it.slug) }
                .thenByDescending { it.lastReadAt },
        )
    }

    // ── 自动更新检查（启动一次）──
    val settingsRepo = remember { ReaderSettingsRepository(appCtx) }
    var updateServerUrl by remember { mutableStateOf(BuildConfig.DEFAULT_UPDATE_SERVER) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var updateDialogAutoCheck by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        updateServerUrl = settingsRepo.settingsFlow.first().updateServerUrl
        UpdateManager(appCtx).check(updateServerUrl)
            .onSuccess { info ->
                if (info != null) {
                    updateDialogAutoCheck = true
                    showUpdateDialog = true
                }
            }
            .onFailure {
                // 启动时的自动检查失败原先完全静默，用户只会觉得「一直没有更新」。
                // 这里给一次性提示，但 24h 内最多一次，避免每次冷启动都打扰。
                val prefs = context.getSharedPreferences("update_check", Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                if (now - prefs.getLong(KEY_LAST_FAIL_TOAST, 0L) > FAIL_TOAST_INTERVAL_MS) {
                    prefs.edit().putLong(KEY_LAST_FAIL_TOAST, now).apply()
                    Toast.makeText(
                        context,
                        "检查更新失败：更新通道暂时不可达，可稍后在设置中重试",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
    }

    if (showUpdateDialog) {
        UpdateDialog(
            serverUrl = updateServerUrl,
            autoCheck = updateDialogAutoCheck,
            onServerUrlChange = { newUrl ->
                updateServerUrl = newUrl
                scope.launch { settingsRepo.update { it.copy(updateServerUrl = newUrl) } }
            },
            onDismiss = { showUpdateDialog = false },
        )
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = null,
                actions = {
                    Icon(
                        imageVector = MetaIcons.Search,
                        contentDescription = "搜索书库",
                        tint = GlassTokens.Label,
                        modifier = Modifier
                            .clickable(onClick = onBrowseLibrary)
                            .padding(6.dp)
                            .size(24.dp),
                    )
                    Icon(
                        imageVector = MetaIcons.SystemUpdate,
                        contentDescription = "检查更新",
                        tint = GlassTokens.Label,
                        modifier = Modifier
                            .clickable {
                                updateDialogAutoCheck = false
                                showUpdateDialog = true
                            }
                            .padding(6.dp)
                            .size(24.dp),
                    )
                },
            )
        },
        containerColor = Color.Transparent,
    ) { padding ->
        val pullState = rememberPullRefreshState(
            refreshing = state.isLoading,
            onRefresh = { viewModel.refresh() },
        )
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .pullRefresh(pullState),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // ① 继续阅读（空书架则给引导卡）
                item {
                    if (continueBooks.isEmpty()) {
                        if (!state.isLoading) StartReadingCard(onBrowseLibrary = onBrowseLibrary)
                    } else {
                        ContinueReadingSection(
                            books = continueBooks,
                            onBookClick = onBookClick,
                            onOpenShelf = onOpenShelf,
                        )
                    }
                }

                // ② 追更：本地书架 + 更新标记（无书时整块隐藏）
                if (followBooks.isNotEmpty()) {
                    item {
                        FollowingSection(
                            books = followBooks,
                            onBookClick = onBookClick,
                            onOpenShelf = onOpenShelf,
                        )
                    }
                }

                // ③ 公告（后端运营位，没有就收起）
                if (!state.home?.announcements.isNullOrEmpty()) {
                    item {
                        AnnouncementBar(items = state.home?.announcements.orEmpty())
                    }
                }

                // ④ 本周主推拼贴（热度书目前三）
                if (state.popular.size >= 3) {
                    item {
                        EditorialPicksSection(books = state.popular, onBookClick = onBookClick)
                    }
                }

                // ⑤ 榜单 Tabs
                item {
                    RankBoardSection(
                        popularity = state.popularity,
                        monthly = state.monthly,
                        latest = state.latest,
                        onBookClick = onBookClick,
                        onViewAll = onBrowseLibrary,
                    )
                }

                // ⑥ 精选书单（后端运营位）
                if (!state.home?.featuredBooklists.isNullOrEmpty()) {
                    item {
                        BooklistsSection(
                            items = state.home?.featuredBooklists.orEmpty(),
                            onBooklistClick = onBooklistClick,
                        )
                    }
                }

                // ⑦ 加载 / 失败态
                if (state.isLoading && state.popular.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = GlassTokens.SystemBlue,
                            )
                        }
                    }
                } else if (state.error != null && state.popular.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            TextButton(onClick = { viewModel.refresh() }) {
                                Text(
                                    text = "加载失败，点击重试",
                                    color = GlassTokens.SystemBlue,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }

                // ⑧ 书库入口
                item {
                    Spacer(Modifier.height(4.dp))
                    LibraryEntryCard(onBrowseLibrary = onBrowseLibrary)
                }
            }
            PullRefreshIndicator(
                refreshing = state.isLoading,
                state = pullState,
                modifier = Modifier.align(Alignment.TopCenter),
                contentColor = GlassTokens.SystemBlue,
            )
        }
    }
}
