package com.xiaoswz.reader.ui.bookstore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoswz.reader.data.BookRepository
import com.xiaoswz.reader.data.api.HomeResponse
import com.xiaoswz.reader.data.api.LeaderboardEntry
import com.xiaoswz.reader.data.backend.BackendRepository
import com.xiaoswz.reader.data.booklist.BooklistRepository
import com.xiaoswz.reader.data.cache.CatalogCache
import com.xiaoswz.reader.data.cache.LeaderboardCache
import com.xiaoswz.reader.data.model.BookDto
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 首页 ViewModel（0.20.7 改版）：一次并行拉齐首页要用的五路数据，任何一路失败都不拖垮整页。
 *
 * - popular  热度书目（本周主推拼贴的数据源，同时也是书库热度榜的兜底）
 * - latest   最新上架（榜单「新书」页签）
 * - home     运营位：banner / 精选书单 / 公告（复用后端 /api/home）
 * - popularity / monthly  热度榜、月票榜（后端 /api/leaderboards/{board}）
 *
 * 全部采用「网络优先 → 缓存兜底」：弱网下先显示上一次的内容，不让首页变成空壳。
 */
data class HomeUiState(
    val popular: List<BookDto> = emptyList(),
    val latest: List<BookDto> = emptyList(),
    val home: HomeResponse? = null,
    val popularity: List<LeaderboardEntry> = emptyList(),
    val monthly: List<LeaderboardEntry> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

class HomeViewModel(
    private val repository: BookRepository = BookRepository(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    /** 重新加载首页（下拉刷新 / 首次进入） */
    fun refresh() {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val popularJob = async { repository.getBooks(page = 1, sort = "popular", search = null) }
            val latestJob = async { repository.getBooks(page = 1, sort = "latest", search = null) }
            val homeJob = async { BooklistRepository.getHome() }
            val popularityJob = async { BackendRepository.getLeaderboard("popularity") }
            val monthlyJob = async { BackendRepository.getLeaderboard("monthly") }

            val popularResult = popularJob.await()
            val latestResult = latestJob.await()
            val homeResult = homeJob.await()
            val popularityResult = popularityJob.await()
            val monthlyResult = monthlyJob.await()

            val popular = popularResult.getOrNull()?.books.orEmpty()
                .ifEmpty { CatalogCache.get("popular")?.books.orEmpty() }
            val latest = latestResult.getOrNull()?.books.orEmpty()
                .ifEmpty { CatalogCache.get("latest")?.books.orEmpty() }
            val popularity = popularityResult.getOrNull()?.entries
                ?: LeaderboardCache.get("popularity")?.entries.orEmpty()
            val monthly = monthlyResult.getOrNull()?.entries
                ?: LeaderboardCache.get("monthly")?.entries.orEmpty()

            _uiState.update { old ->
                old.copy(
                    popular = popular,
                    latest = latest,
                    // 运营位失败时保留上一次结果（HomeSection 是一次性拉取，失败即无 banner）
                    home = homeResult.getOrNull() ?: old.home,
                    popularity = popularity,
                    monthly = monthly,
                    isLoading = false,
                    // 只有连书目都拿不到才算错误，榜单/运营位缺失各自静默降级
                    error = if (popular.isEmpty() && latest.isEmpty()) {
                        popularResult.exceptionOrNull()?.message ?: "网络异常，请稍后重试"
                    } else null,
                )
            }
        }
    }
}
