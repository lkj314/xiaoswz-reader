package com.xiaoswz.reader.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoswz.reader.data.api.ReadingStats
import com.xiaoswz.reader.data.social.SocialRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ReadingStatsUiState(
    val stats: ReadingStats? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    /** 后端不可达时用本地累计时长兜底展示 */
    val offlineFallback: Boolean = false,
)

class ReadingStatsViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(ReadingStatsUiState())
    val uiState: StateFlow<ReadingStatsUiState> = _uiState.asStateFlow()

    /**
     * @param localSeconds 本地累计阅读秒数（ReadingTimeTracker），后端不可达时用于兜底，
     *                     避免离线用户看到「加载失败」而其实本地一直在计时。
     */
    fun load(localSeconds: Long = 0L) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            SocialRepository.getReadingStats()
                .onSuccess { s ->
                    _uiState.value = _uiState.value.copy(
                        stats = s,
                        isLoading = false,
                        offlineFallback = false,
                    )
                }
                .onFailure { e ->
                    val localMin = (localSeconds / 60).toInt()
                    val fallback = if (localMin > 0) {
                        ReadingStats(totalMin = localMin)
                    } else {
                        null
                    }
                    _uiState.value = _uiState.value.copy(
                        stats = fallback,
                        isLoading = false,
                        error = e.message ?: "加载失败",
                        offlineFallback = fallback != null,
                    )
                }
        }
    }
}
