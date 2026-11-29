package com.xiaoswz.reader.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xiaoswz.reader.ui.theme.GlassTokens
import com.xiaoswz.reader.ui.theme.MetaIcons

/**
 * 分区标题 + 可选的右侧动作。
 *
 * 0.20.7 修正：动作原先用 MetaButton 且带 `weight(1f)`，Spacer 与按钮各占剩余空间的一半，
 * 「查看全部」被拉成半个屏幕宽的胶囊（MetaButton 默认 fillMaxWidth 的老陷阱）。
 * 分区标题的动作本质是文字链，改成「文字 + 箭头」后不再受按钮默认宽度影响。
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (actionLabel != null) {
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onAction ?: {})
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = GlassTokens.SystemBlue,
                )
                Spacer(Modifier.width(2.dp))
                Icon(
                    imageVector = MetaIcons.ArrowForward,
                    contentDescription = null,
                    tint = GlassTokens.SystemBlue,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
