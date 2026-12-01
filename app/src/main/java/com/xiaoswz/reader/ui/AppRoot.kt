package com.xiaoswz.reader.ui

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.xiaoswz.reader.ui.components.LocalShimmerProgress
import com.xiaoswz.reader.data.settings.AppSettingsRepository
import com.xiaoswz.reader.data.settings.AppThemeMode
import com.xiaoswz.reader.data.bookshelf.BookshelfRepository
import com.xiaoswz.reader.data.api.ApiClient
import com.xiaoswz.reader.data.api.BackendClient
import com.xiaoswz.reader.data.sync.SyncRepository
import com.xiaoswz.reader.data.stats.ReadingTimeTracker
import com.xiaoswz.reader.data.auth.AuthRepository
import com.xiaoswz.reader.ui.bookstore.HomeScreen
import com.xiaoswz.reader.ui.bookstore.BookLibraryScreen
import com.xiaoswz.reader.ui.community.CommunityScreen
import com.xiaoswz.reader.ui.booklist.BooklistsScreen
import com.xiaoswz.reader.ui.booklist.BooklistDetailScreen
import com.xiaoswz.reader.ui.detail.BookDetailScreen
import com.xiaoswz.reader.ui.me.MeScreen
import com.xiaoswz.reader.ui.annotation.AnnotationCenterScreen
import com.xiaoswz.reader.ui.download.DownloadCenterScreen
import com.xiaoswz.reader.ui.offline.OfflineLibraryScreen
import com.xiaoswz.reader.ui.shelf.ShelfLabScreen
import com.xiaoswz.reader.ui.detail.CharacterDetailScreen
import com.xiaoswz.reader.ui.creator.CreatorHubScreen
import com.xiaoswz.reader.ui.creator.CharacterAdminScreen
import com.xiaoswz.reader.ui.creator.BookAdminScreen
import com.xiaoswz.reader.ui.creator.AnnouncementAdminScreen
import com.xiaoswz.reader.ui.creator.AuthorLogAdminScreen
import com.xiaoswz.reader.ui.detail.AuthorLogDetailScreen
import com.xiaoswz.reader.ui.detail.BookCircleScreen
import com.xiaoswz.reader.ui.detail.BookCircleHubScreen
import com.xiaoswz.reader.ui.detail.ExchangeScreen
import com.xiaoswz.reader.ui.detail.BoardScreen
import com.xiaoswz.reader.ui.detail.FundListScreen
import com.xiaoswz.reader.ui.detail.FundDetailScreen
import com.xiaoswz.reader.ui.detail.CoinScreen
import com.xiaoswz.reader.ui.reader.ReaderScreen
import com.xiaoswz.reader.ui.reader.SegmentCommentListScreen
import com.xiaoswz.reader.ui.settings.SettingsScreen
import com.xiaoswz.reader.ui.settings.UserCenterScreen
import com.xiaoswz.reader.ui.settings.AccountScreen
import com.xiaoswz.reader.ui.bookshelf.BookshelfScreen
import com.xiaoswz.reader.ui.profile.UserProfileScreen
import com.xiaoswz.reader.ui.profile.ReadingStatsScreen
import com.xiaoswz.reader.ui.plugin.PluginPlazaScreen
import com.xiaoswz.reader.ui.theme.SurfReaderTheme
import com.xiaoswz.reader.ui.components.WhaleBackground
import com.xiaoswz.reader.ui.theme.WhaleColors
import com.xiaoswz.reader.R
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.shape.RoundedCornerShape

object Routes {
    const val HOME = "home"
    const val BOOKLIBRARY = "booklibrary"
    const val BOOKSHELF = "bookshelf"
    const val COMMUNITY = "community"
    const val BOOKLISTS = "booklists"
    const val SETTINGS = "settings"
    const val ACCOUNT = "account"
    const val DETAIL = "detail/{slug}"
    const val READER = "reader/{bookSlug}/{chapterId}"
    const val CHARACTER = "character/{characterId}" // 0.14.0 角色互动：角色详情
    const val BOOKLIST_DETAIL = "booklist/{id}"
    const val USER_PROFILE = "user/{id}"
    const val READING_STATS = "reading-stats"
    const val USER_CENTER = "user-center"
    const val PLUGIN_PLAZA = "plugin-plaza" // 0.12.0 创意工坊 · 插件广场
    const val CREATOR = "creator" // 0.14.1 创作者中心：App 内嵌管理模块（仅 admin）
    const val CHARACTER_ADMIN = "character-admin/{src}/{bookId}" // 角色录入（指定书籍）
    const val BOOK_ADMIN = "book-admin" // 书籍元数据编辑
    const val ANNOUNCEMENT_ADMIN = "announcement-admin" // 公告管理
    const val SEGMENT_COMMENTS = "segment-comments/{bookSlug}" // 0.15.3 段评独立全屏页（跨章聚合）

    // 0.20.6 底栏收敛：设置/书单/工坊降为「我的」下的二级入口
    const val ME = "me"
    const val ANNOTATION_CENTER = "annotation-center"
    const val DOWNLOAD_CENTER = "download-center"
    const val OFFLINE_LIBRARY = "offline-library" // 0.22.3 整库离线下载
    const val SHELF_LAB = "shelf-lab" // 0.22.4 立体书架样张（实验）

    // slug 可能含中文，必须 URL 编码后再拼路由
    fun detail(slug: String) = "detail/${Uri.encode(slug)}"
    fun reader(bookSlug: String, chapterId: String) =
        "reader/${Uri.encode(bookSlug)}/${Uri.encode(chapterId)}"
    fun character(characterId: String) = "character/${Uri.encode(characterId)}"
    fun characterAdmin(src: String, bookId: String) =
        "character-admin/${Uri.encode(src)}/${Uri.encode(bookId)}"
    fun bookAdmin() = "book-admin"
    fun announcementAdmin() = "announcement-admin"
    fun booklist(id: String) = "booklist/$id"
    fun user(id: String) = "user/$id"
    fun segmentComments(slug: String) = "segment-comments/${Uri.encode(slug)}"

    const val AUTHOR_LOG_DETAIL = "author-log-detail/{slug}" // 0.16.5 作者日志全屏时间线（读者）
    const val AUTHOR_LOG_ADMIN = "author-log-admin" // 0.16.5 作者日志管理（仅 admin）

    // 0.17.0 书圈经济体
    const val BOOK_CIRCLE = "book-circle/{slug}" // 书圈主页（读者，按书）
    const val COIN = "coin" // 书币账本（个人透明流水）
    // 0.18 书圈金融模拟器
    const val CIRCLE_HUB = "circle-hub" // 书圈专区（导航【书圈】Tab 聚合仪表盘）
    const val EXCHANGE = "exchange/{fromBookId}/{toBookId}" // 书币交易所（按交易对）
    const val BOARD = "board/{bookId}" // 董事会（董事权限操作）
    // 0.19 个人钱包：理财产品列表 + 详情
    const val FUNDS = "funds" // 理财产品发现（从书圈钱包进入）
    const val FUND_DETAIL = "fund/{fundId}" // 理财产品详情（认购/赎回/董事会挖稳定币）
    fun authorLogDetail(slug: String) = "author-log-detail/${Uri.encode(slug)}"
    fun authorLogAdmin() = "author-log-admin"
    fun bookCircle(slug: String) = "book-circle/${Uri.encode(slug)}"
    fun coin() = "coin"
    fun circleHub() = "circle-hub"
    fun exchange(fromBookId: String, toBookId: String) = "exchange/${Uri.encode(fromBookId)}/${Uri.encode(toBookId)}"
    fun board(bookId: String) = "board/${Uri.encode(bookId)}"
    fun funds() = "funds"
    fun fund(fundId: String) = "fund/${Uri.encode(fundId)}"
}

/** 顶层目标（显示底部导航栏），详情/阅读器为覆盖式全屏，不显示底栏 */
private val TopLevelRoutes = setOf(
    Routes.HOME,
    Routes.BOOKSHELF,
    Routes.COMMUNITY,
    Routes.CIRCLE_HUB,
    Routes.ME,
)

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: Int,
)

/**
 * 0.20.6 底栏 7 → 5：设置/书单/工坊收进「我的」，单手可及；
 * 原入口仍 ≤2 次点击可达（我的 → 设置 / 书单 / 创意工坊）。
 */
private val BottomTabs = listOf(
    BottomTab(Routes.HOME, "首页", R.drawable.ic_nav_wave),
    BottomTab(Routes.BOOKSHELF, "书架", R.drawable.ic_nav_books),
    BottomTab(Routes.COMMUNITY, "社区", R.drawable.ic_nav_compass),
    BottomTab(Routes.CIRCLE_HUB, "书圈", R.drawable.ic_nav_wallet),
    BottomTab(Routes.ME, "我的", R.drawable.ic_nav_user),
)

// 全应用页面转场：横向滑动 + 淡入（书城→详情→阅读不再硬切）
private val EnterTransitionX: androidx.compose.animation.EnterTransition =
    androidx.compose.animation.slideInHorizontally(
        initialOffsetX = { it },
        animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
    ) + fadeIn(animationSpec = tween(300))

private val ExitTransitionX: androidx.compose.animation.ExitTransition =
    androidx.compose.animation.slideOutHorizontally(
        targetOffsetX = { -it },
        animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
    ) + fadeOut(animationSpec = tween(300))

private val PopEnterTransitionX: androidx.compose.animation.EnterTransition =
    androidx.compose.animation.slideInHorizontally(
        initialOffsetX = { -it },
        animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
    ) + fadeIn(animationSpec = tween(300))

private val PopExitTransitionX: androidx.compose.animation.ExitTransition =
    androidx.compose.animation.slideOutHorizontally(
        targetOffsetX = { it },
        animationSpec = tween(300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
    ) + fadeOut(animationSpec = tween(300))

/** 底部导航切换：回到起始目的地之上再跳转，避免堆叠 */
private fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(Routes.HOME) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val appSettings = remember { AppSettingsRepository(context.applicationContext) }
    // 0.22.0：云同步发现「另一台设备读到了别处」时提示一次（不再静默改掉本机进度）
    var progressConflicts by remember {
        mutableStateOf<List<SyncRepository.ProgressConflict>>(emptyList())
    }
    // 启动即恢复书架：清空过大的 data: 封面（防 CursorWindow 溢出崩溃），并联网按 slug 重新拉取封面写回
    LaunchedEffect(Unit) {
        val shelf = BookshelfRepository(context.applicationContext)
        shelf.repairCovers { slug -> ApiClient.api.getBookDetail(bookId = slug).coverUrl }
        // 无条件注入后端身份（设备头 + 地址），保证投票/评分/评论等互动调用有身份，
        // 与云同步解耦（同步可能被节流跳过，但互动调用不应等同步）。
        BackendClient.setDeviceId(appSettings.getDeviceId())
        BackendClient.setBaseUrl(appSettings.getBackendBaseUrl())
        // 恢复登录态（Bearer 令牌注入）+ 刷新角色 / 禁言状态；
        // 失败静默，绝不阻塞本地阅读。
        AuthRepository.applyStoredToken()
        AuthRepository.refreshSession()
        // 启动节流云同步（离线优先，不阻塞 UI；后端未启动也不影响本地使用）
        SyncRepository(context.applicationContext).syncIfNeeded()
        // 同步可能覆盖了本机进度：若有跨设备冲突，启动后提示一次
        progressConflicts = SyncRepository.consumeConflicts()
        // 补传离线期间累计的阅读时长（失败静默，待传项保留）
        ReadingTimeTracker.flush(context.applicationContext)
        // 0.22.2：书源改走独立后端代理（CDN 缓存能挡掉大部分回源，省 Neon 额度）。
        // 先探后端健康：探不通就保持直连主站，行为与 0.22.1 一致，不会更差。
        runCatching { ApiClient.enableProxyIfReachable(appSettings.getBackendBaseUrl()) }
    }
    val themeMode by appSettings.themeModeFlow.collectAsState(initial = AppThemeMode.SYSTEM)
    // v2.1 改为浅色玻璃默认：SYSTEM 跟随改为强制浅色；用户仍可在设置中选择「深色」
    val darkTheme = when (themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        else -> false
    }
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(1100); showSplash = false }

    // 0.20.4 性能修复：全 App 只跑这一个流光动画，供所有骨架屏共享读取
    // （旧版每个骨架 cell 各起一个无限动画，一屏几十个 → 整屏持续重绘、观感像一直在加载）
    val shimmerTransition = rememberInfiniteTransition(label = "appShimmer")
    val shimmerProgress = shimmerTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
        ),
        label = "appShimmerProgress",
    )

    // 注：封面/头像的 Coil 双层缓存（内存 25% 堆 + 磁盘 50MB）已改由 SurfReaderApp
    // 实现 ImageLoaderFactory 注入为进程单例，这里不再通过 LocalImageLoader 提供
    // （LocalImageLoader 已废弃且不设置单例，混用会生成第二个无缓存实例）。
    CompositionLocalProvider(
        LocalShimmerProgress provides shimmerProgress,
    ) {
        SurfReaderTheme(darkTheme = darkTheme) {
            AnimatedVisibility(
                visible = showSplash,
                exit = fadeOut(animationSpec = tween(300)),
            ) { SplashScreen() }
            AnimatedVisibility(
                visible = !showSplash,
                enter = fadeIn(animationSpec = tween(500)),
            ) { AppShell() }

            if (progressConflicts.isNotEmpty()) {
                AlertDialog(
                    onDismissRequest = { progressConflicts = emptyList() },
                    title = { Text("阅读进度已同步") },
                    text = {
                        val lines = progressConflicts.take(3).joinToString("\n") {
                            "《${it.bookTitle}》在其他设备上读到新章节"
                        }
                        Text(
                            lines + "\n\n本机进度已跟随云端更新。" +
                                "如需从原来的位置继续，可在书架中重新打开该书。",
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { progressConflicts = emptyList() }) {
                            Text("知道了")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun AppShell() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in TopLevelRoutes
    // 阅读器保留自身独立主题背景，不叠加全局深海图
    val showGlobalBg = currentRoute != Routes.READER

    Box(modifier = Modifier.fillMaxSize()) {
        if (showGlobalBg) {
            WhaleBackground {}
        }
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                AnimatedVisibility(visible = showBottomBar) {
                    NavigationBar {
                        BottomTabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { navController.navigateTopLevel(tab.route) },
                                icon = { Icon(painter = painterResource(tab.icon), contentDescription = null) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onBookClick = { slug -> navController.navigate(Routes.detail(slug)) },
                        onBrowseLibrary = { navController.navigate(Routes.BOOKLIBRARY) },
                        onOpenShelf = { navController.navigateTopLevel(Routes.BOOKSHELF) },
                        onBooklistClick = { id -> navController.navigate(Routes.booklist(id)) },
                    )
                }

                composable(Routes.BOOKLIBRARY) {
                    BookLibraryScreen(
                        onBookClick = { slug -> navController.navigate(Routes.detail(slug)) },
                    )
                }

                composable(Routes.BOOKSHELF) {
                    BookshelfScreen(
                        onBookClick = { slug, chapterId ->
                            navController.navigate(Routes.reader(slug, chapterId))
                        },
                    )
                }

                composable(Routes.COMMUNITY) {
                    CommunityScreen(
                        onAccountClick = { navController.navigate(Routes.ACCOUNT) },
                        onUserClick = { id -> navController.navigate(Routes.user(id)) },
                        onBooklistClick = { id -> navController.navigate(Routes.booklist(id)) },
                        onReadingStats = { navController.navigate(Routes.READING_STATS) },
                    )
                }

                composable(Routes.BOOKLISTS) {
                    BooklistsScreen(
                        onBack = { navController.popBackStack() },
                        onBooklistClick = { id -> navController.navigate(Routes.booklist(id)) },
                        onAccountClick = { navController.navigate(Routes.ACCOUNT) },
                    )
                }

                composable(
                    route = Routes.BOOKLIST_DETAIL,
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    BooklistDetailScreen(
                        booklistId = id,
                        onBack = { navController.popBackStack() },
                        onUserClick = { uid -> navController.navigate(Routes.user(uid)) },
                        onBookClick = { slug -> navController.navigate(Routes.detail(slug)) },
                    )
                }

                composable(
                    route = Routes.USER_PROFILE,
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val id = entry.arguments?.getString("id").orEmpty()
                    UserProfileScreen(
                        userId = id,
                        onBack = { navController.popBackStack() },
                        onBooklistClick = { bid -> navController.navigate(Routes.booklist(bid)) },
                        onBookClick = { slug -> navController.navigate(Routes.detail(slug)) },
                    )
                }

                composable(
                    route = Routes.READING_STATS,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    ReadingStatsScreen(
                        onBack = { navController.popBackStack() },
                        onAccountClick = { navController.navigate(Routes.ACCOUNT) },
                    )
                }

                // ── 0.20.6 「我的」聚合 + 标注中心 + 下载中心 ──
                composable(Routes.ME) {
                    MeScreen(
                        onOpenUserCenter = { navController.navigate(Routes.USER_CENTER) },
                        onOpenStats = { navController.navigate(Routes.READING_STATS) },
                        onOpenAnnotations = { navController.navigate(Routes.ANNOTATION_CENTER) },
                        onOpenDownloads = { navController.navigate(Routes.DOWNLOAD_CENTER) },
                        onOpenOfflineLibrary = { navController.navigate(Routes.OFFLINE_LIBRARY) },
                        onOpenShelfLab = { navController.navigate(Routes.SHELF_LAB) },
                        onOpenBooklists = { navController.navigate(Routes.BOOKLISTS) },
                        onOpenPlugins = { navController.navigate(Routes.PLUGIN_PLAZA) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenReader = { slug, chapterId ->
                            navController.navigate(Routes.reader(slug, chapterId))
                        },
                    )
                }

                composable(
                    route = Routes.ANNOTATION_CENTER,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    AnnotationCenterScreen(
                        onBack = { navController.popBackStack() },
                        onOpen = { bookId, chapterId ->
                            navController.navigate(Routes.reader(bookId, chapterId))
                        },
                    )
                }

                composable(
                    route = Routes.DOWNLOAD_CENTER,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    DownloadCenterScreen(
                        onBack = { navController.popBackStack() },
                        onOpenBook = { slug -> navController.navigate(Routes.detail(slug)) },
                    )
                }

                composable(
                    route = Routes.OFFLINE_LIBRARY,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    OfflineLibraryScreen(
                        onBack = { navController.popBackStack() },
                        onOpenBook = { slug -> navController.navigate(Routes.detail(slug)) },
                    )
                }

                composable(
                    route = Routes.SHELF_LAB,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    ShelfLabScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onUserCenterClick = { navController.navigate(Routes.USER_CENTER) },
                        onCreatorClick = { navController.navigate(Routes.CREATOR) },
                    )
                }

                composable(Routes.CREATOR) {
                    CreatorHubScreen(
                        onBack = { navController.popBackStack() },
                        onCharacters = { navController.navigate(Routes.characterAdmin("", "")) },
                        onBooks = { navController.navigate(Routes.bookAdmin()) },
                        onAnnouncements = { navController.navigate(Routes.announcementAdmin()) },
                        onAuthorLogs = { navController.navigate(Routes.authorLogAdmin()) },
                        onCoin = { navController.navigate(Routes.coin()) },
                    )
                }

                composable(Routes.AUTHOR_LOG_ADMIN) {
                    AuthorLogAdminScreen(onBack = { navController.popBackStack() })
                }

                composable(
                    route = Routes.AUTHOR_LOG_DETAIL,
                    arguments = listOf(navArgument("slug") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val slug = entry.arguments?.getString("slug").orEmpty()
                    AuthorLogDetailScreen(
                        bookId = slug,
                        bookTitle = null,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(
                    route = Routes.BOOK_CIRCLE,
                    arguments = listOf(navArgument("slug") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val slug = entry.arguments?.getString("slug").orEmpty()
                    BookCircleScreen(
                        bookId = slug,
                        bookTitle = null,
                        onBack = { navController.popBackStack() },
                        onExchangeClick = { bid -> navController.navigate(Routes.exchange(bid, bid)) },
                        onBoardClick = { bid -> navController.navigate(Routes.board(bid)) },
                    )
                }

                composable(
                    route = Routes.CIRCLE_HUB,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    BookCircleHubScreen(
                        onBack = { navController.popBackStack() },
                        onBookClick = { bid -> navController.navigate(Routes.bookCircle(bid)) },
                        onFundsClick = { navController.navigate(Routes.funds()) },
                    )
                }

                composable(
                    route = Routes.EXCHANGE,
                    arguments = listOf(
                        navArgument("fromBookId") { type = NavType.StringType },
                        navArgument("toBookId") { type = NavType.StringType },
                    ),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val from = entry.arguments?.getString("fromBookId").orEmpty()
                    val to = entry.arguments?.getString("toBookId").orEmpty()
                    ExchangeScreen(
                        fromBookId = from,
                        toBookId = to,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(
                    route = Routes.BOARD,
                    arguments = listOf(navArgument("bookId") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val bid = entry.arguments?.getString("bookId").orEmpty()
                    BoardScreen(
                        bookId = bid,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(
                    route = Routes.FUNDS,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    FundListScreen(
                        onBack = { navController.popBackStack() },
                        onFundClick = { fid -> navController.navigate(Routes.fund(fid)) },
                    )
                }

                composable(
                    route = Routes.FUND_DETAIL,
                    arguments = listOf(navArgument("fundId") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val fid = entry.arguments?.getString("fundId").orEmpty()
                    FundDetailScreen(
                        fundId = fid,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(
                    route = Routes.COIN,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    CoinScreen(onBack = { navController.popBackStack() })
                }

                composable(
                    route = Routes.CHARACTER_ADMIN,
                    arguments = listOf(
                        navArgument("src") { type = NavType.StringType },
                        navArgument("bookId") { type = NavType.StringType },
                    ),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val src = entry.arguments?.getString("src").orEmpty()
                    val bookId = entry.arguments?.getString("bookId").orEmpty()
                    CharacterAdminScreen(
                        bookSourceId = src,
                        bookId = bookId,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(
                    route = Routes.BOOK_ADMIN,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    BookAdminScreen(
                        onBack = { navController.popBackStack() },
                        onManageCharacters = { src, id -> navController.navigate(Routes.characterAdmin(src, id)) },
                    )
                }

                composable(
                    route = Routes.ANNOUNCEMENT_ADMIN,
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) {
                    AnnouncementAdminScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.PLUGIN_PLAZA) {
                    PluginPlazaScreen(
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.USER_CENTER) {
                    UserCenterScreen(
                        onBack = { navController.popBackStack() },
                        onAccountClick = { navController.navigate(Routes.ACCOUNT) },
                        onReadingStats = { navController.navigate(Routes.READING_STATS) },
                    )
                }

                composable(Routes.ACCOUNT) {
                    AccountScreen(onBack = { navController.popBackStack() })
                }

                composable(
                    route = Routes.DETAIL,
                    arguments = listOf(navArgument("slug") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val slug = entry.arguments?.getString("slug").orEmpty()
                    BookDetailScreen(
                        slug = slug,
                        onBack = { navController.popBackStack() },
                        onChapterClick = { chapterId ->
                            navController.navigate(Routes.reader(slug, chapterId))
                        },
                        onBookClick = { s -> navController.navigate(Routes.detail(s)) },
                        onAccountClick = { navController.navigate(Routes.ACCOUNT) },
                        onCharacterClick = { characterId ->
                            navController.navigate(Routes.character(characterId))
                        },
                        onAuthorLogClick = { navController.navigate(Routes.authorLogDetail(slug)) },
                        onBookCircleClick = { navController.navigate(Routes.bookCircle(slug)) },
                    )
                }

                composable(
                    route = Routes.CHARACTER,
                    arguments = listOf(navArgument("characterId") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val characterId = entry.arguments?.getString("characterId").orEmpty()
                    CharacterDetailScreen(
                        characterId = characterId,
                        onBack = { navController.popBackStack() },
                        onAccountClick = { navController.navigate(Routes.ACCOUNT) },
                    )
                }

                composable(
                    route = Routes.READER,
                    arguments = listOf(
                        navArgument("bookSlug") { type = NavType.StringType },
                        navArgument("chapterId") { type = NavType.StringType },
                    ),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val bookSlug = entry.arguments?.getString("bookSlug").orEmpty()
                    val chapterId = entry.arguments?.getString("chapterId").orEmpty()
                    ReaderScreen(
                        bookSlug = bookSlug,
                        chapterId = chapterId,
                        onBack = { navController.popBackStack() },
                        onOpenAllSegments = { navController.navigate(Routes.segmentComments(bookSlug)) },
                    )
                }

                composable(
                    route = Routes.SEGMENT_COMMENTS,
                    arguments = listOf(navArgument("bookSlug") { type = NavType.StringType }),
                    enterTransition = { EnterTransitionX },
                    exitTransition = { ExitTransitionX },
                    popEnterTransition = { PopEnterTransitionX },
                    popExitTransition = { PopExitTransitionX },
                ) { entry ->
                    val segBookSlug = entry.arguments?.getString("bookSlug").orEmpty()
                    SegmentCommentListScreen(
                        bookSlug = segBookSlug,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        }
    }
}

/** 品牌闪屏：Meta 白底 — 钴蓝圆角品牌标 + 墨色品牌字，无彩色光斑 */
@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WhaleColors.GradientSplash),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // 品牌徽标：钴蓝圆角方块 + 白色海浪 logo
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(WhaleColors.OceanMid),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_surf_logo),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    colorFilter = ColorFilter.tint(Color.White, BlendMode.SrcIn),
                )
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = "冲浪阅读",
                fontSize = 32.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF0A1317),
                letterSpacing = 2.sp,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = "Surf Reader",
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFF5D6C7B),
            )
        }

        // 底部加载指示条
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 64.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(WhaleColors.OceanMid.copy(alpha = 0.35f)),
            )
        }
    }
}
