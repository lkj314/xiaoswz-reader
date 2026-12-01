package com.xiaoswz.reader.ui.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import com.xiaoswz.reader.ui.components.AppTopBar
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 立体书架样张（0.22.4 · 实验路由 shelf-lab）。
 *
 * 参考「轻小说文库 Flutter 客户端」（mikufoxxx/Wenku8_Flutter, GPL-2.0）的**视觉思路**，
 * 代码为独立重写，未复制其实现：
 *
 *   1. 全局统一的「深度向量」——每 1 单位封面宽度向里走 (depthX, depthY)；
 *   2. 一本书 = 三个面：封面（前）、书脊（左）、顶面（上），三面用不同渐变区分明暗；
 *   3. 书厚与间距都由封面宽度推导，保证不同尺寸下比例一致；
 *   4. 滚动驱动一个连续的 focus 浮点值，各书按与 focus 的距离做轻微上浮/缩放（弧形书架感）；
 *   5. 拖动结束后吸附到最近一格，模拟"拨书"。
 *
 * 这里只做静态样张：不做入场动画、不做真实封面加载，目的是先在手机上确认
 * **观感与帧率**是否值得铺开。
 */

/** 书籍几何参数（单位：dp），按封面宽度推导 */
private object ShelfGeometry {
    /** 深度向量：每 1dp 封面宽度，向"里"走 (dx, dy) */
    const val DEPTH_X = 0.48f
    const val DEPTH_Y = -0.20f

    const val COVER_WIDTH = 110f
    const val GAP = 10f

    /** 书脊厚度：封面宽度的 10%，钳在 8~16 */
    fun spineFor(coverWidth: Float): Float = (coverWidth * 0.10f).coerceIn(8f, 16f)

    /** 相邻两书的水平步距 */
    fun pitchFor(coverWidth: Float): Float = spineFor(coverWidth) + coverWidth * DEPTH_X + GAP

    /** 书本高度 = 封面宽 × 1.42（常见 32 开比例） */
    fun heightFor(coverWidth: Float): Float = coverWidth * 1.42f
}

/** 样张数据：颜色 + 书名（真实接入时换成封面图） */
private data class LabBook(val title: String, val base: Color, val subtitle: String)

private val LAB_BOOKS = listOf(
    LabBook("抢救民国", Color(0xFF3E5C76), "第一卷 · 沉睡"),
    LabBook("长夜将明", Color(0xFF6B4E71), "第二卷 · 破晓"),
    LabBook("潮汐纪年", Color(0xFF2F6D63), "第一卷 · 涨潮"),
    LabBook("孤舟渡口", Color(0xFF8A5A44), "第三卷 · 归岸"),
    LabBook("星屑手记", Color(0xFF4A4E8C), "番外 · 星落"),
)

@Composable
fun ShelfLabScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = remember { Animatable(0f) }
    val measurer = rememberTextMeasurer()

    Scaffold(
        topBar = {
            AppTopBar(
                title = "立体书架 · 样张",
                onBack = onBack,
                showLogo = false,
            )
        },
        containerColor = Color(0xFFF7F4EE), // 奶白，参考原项目"奶白玻璃"基调
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Text(
                "拖动书架试试 · 共 ${LAB_BOOKS.size} 本（样张数据）",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF8A8378),
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    focus.animateTo(
                                        targetValue = focus.value.roundToInt().toFloat(),
                                        animationSpec = tween(260),
                                    )
                                }
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            val pitchPx = ShelfGeometry.pitchFor(ShelfGeometry.COVER_WIDTH) * density
                            scope.launch { focus.snapTo(focus.value - dragAmount / pitchPx) }
                        }
                    },
            ) {
                drawShelf(focus = focus.value, measurer = measurer)
            }
        }
    }
}

/**
 * 绘制整排书。
 * focus 为连续值：0 表示第 1 本居中，1.4 表示第 2 本偏右 40%。
 */
private fun DrawScope.drawShelf(focus: Float, measurer: TextMeasurer) {
    val density = this.density
    val cover = ShelfGeometry.COVER_WIDTH * density
    val spine = ShelfGeometry.spineFor(ShelfGeometry.COVER_WIDTH) * density
    val height = ShelfGeometry.heightFor(ShelfGeometry.COVER_WIDTH) * density
    val pitch = ShelfGeometry.pitchFor(ShelfGeometry.COVER_WIDTH) * density
    val dx = ShelfGeometry.DEPTH_X
    val dy = ShelfGeometry.DEPTH_Y

    val centerY = size.height * 0.52f
    val centerX = size.width * 0.5f
    // 让 focus 对应的那本居中
    val startX = centerX - cover * dx * 0.5f

    // 地板：一条柔和渐变，给"架子"一点支撑感
    val floorTop = centerY + height * 0.5f
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0x00000000), Color(0x14000000)),
            startY = floorTop,
            endY = floorTop + size.height * 0.22f,
        ),
        topLeft = Offset(0f, floorTop),
        size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.22f),
    )

    // 书架托板：一条薄横板，给"书立着"提供支撑感（否则整排书会像漂浮）
    val plankHeight = 10f * density
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color(0xFFE8E2D6), Color(0xFFD9D2C4)),
            startY = floorTop,
            endY = floorTop + plankHeight,
        ),
        topLeft = Offset(0f, floorTop),
        size = androidx.compose.ui.geometry.Size(size.width, plankHeight),
    )
    drawRect(
        color = Color(0x12000000),
        topLeft = Offset(0f, floorTop + plankHeight),
        size = androidx.compose.ui.geometry.Size(size.width, 4f * density),
    )

    // 从远到近绘制，保证近处遮挡远处
    val order = LAB_BOOKS.indices.sortedByDescending { abs(it - focus) }
    for (i in order) {
        val d = i - focus
        if (abs(d) > 4.2f) continue
        val book = LAB_BOOKS[i]

        // 弧形：离焦点越远，越往上"抬"并略微缩小
        val lift = -(d * d) * 3.2f * density
        val scale = (1f - abs(d) * 0.035f).coerceIn(0.86f, 1f)

        val ox = startX + d * pitch
        val oy = centerY + lift
        drawBook(
            book = book,
            originX = ox,
            originY = oy,
            cover = cover * scale,
            spine = spine * scale,
            height = height * scale,
            depthX = dx,
            depthY = dy,
            measurer = measurer,
        )
    }
}

/**
 * 画一本书：顶面 → 书脊 → 封面 → 高光。
 * 三个面的顶点全部由同一个深度向量推导，所以整屏透视始终一致。
 */
private fun DrawScope.drawBook(
    book: LabBook,
    originX: Float,
    originY: Float,
    cover: Float,
    spine: Float,
    height: Float,
    depthX: Float,
    depthY: Float,
    measurer: TextMeasurer,
) {
    val topY = originY - height * 0.5f
    val bottomY = originY + height * 0.5f

    // 关键三点：书脊前沿、封面后沿
    val spineFrontTop = Offset(originX, topY)
    val spineBackTop = Offset(originX + spine, topY + spine * 0.10f)
    val coverBackTop = Offset(spineBackTop.x + cover * depthX, spineBackTop.y + cover * depthY)
    val coverBackBottom = Offset(coverBackTop.x, coverBackTop.y + height)

    // 地面投影：贴在书底（否则会像书浮在空中），宽度跟足迹一致
    val footprint = cover * depthX + spine
    drawOval(
        color = Color(0x1E000000),
        topLeft = Offset(originX + footprint * 0.08f, bottomY - height * 0.015f),
        size = androidx.compose.ui.geometry.Size(footprint * 0.92f, height * 0.055f),
    )

    // ① 顶面：书脊顶边 → 封面顶边
    val topPath = Path().apply {
        moveTo(spineFrontTop.x, spineFrontTop.y)
        lineTo(spineBackTop.x, spineBackTop.y)
        lineTo(coverBackTop.x, coverBackTop.y)
        lineTo(coverBackTop.x - spine, coverBackTop.y - spine * 0.10f)
        close()
    }
    drawPath(
        path = topPath,
        brush = Brush.linearGradient(
            colors = listOf(book.base.lighten(0.34f), book.base.lighten(0.12f)),
            start = spineFrontTop,
            end = coverBackTop,
        ),
    )

    // ② 书脊：左侧窄面，最暗
    val spinePath = Path().apply {
        moveTo(spineFrontTop.x, spineFrontTop.y)
        lineTo(spineBackTop.x, spineBackTop.y)
        lineTo(spineBackTop.x, spineBackTop.y + height)
        lineTo(spineFrontTop.x, spineFrontTop.y + height)
        close()
    }
    drawPath(
        path = spinePath,
        brush = Brush.horizontalGradient(
            colors = listOf(book.base.darken(0.34f), book.base.darken(0.16f)),
            startX = spineFrontTop.x,
            endX = spineBackTop.x,
        ),
    )

    // 书脊竖排书名
    val spineText = measurer.measure(
        text = book.title,
        style = TextStyle(fontSize = (spine * 0.62f / density).sp, color = Color(0xFFF3EFE6)),
    )
    rotate(degrees = 90f, pivot = Offset(originX + spine * 0.5f, topY + height * 0.5f)) {
        drawText(
            textLayoutResult = spineText,
            topLeft = Offset(
                originX + spine * 0.5f - spineText.size.width * 0.5f,
                topY + height * 0.5f - spineText.size.height * 0.5f,
            ),
        )
    }

    // ③ 封面：最亮，带高光条
    val coverPath = Path().apply {
        moveTo(spineBackTop.x, spineBackTop.y)
        lineTo(coverBackTop.x, coverBackTop.y)
        lineTo(coverBackBottom.x, coverBackBottom.y)
        lineTo(spineBackTop.x, spineBackTop.y + height)
        close()
    }
    drawPath(
        path = coverPath,
        brush = Brush.linearGradient(
            colors = listOf(book.base.lighten(0.10f), book.base.darken(0.10f)),
            start = spineBackTop,
            end = coverBackBottom,
        ),
    )

    // 封面上的书名与卷次（贴在斜面上：用同样的深度向量偏移）
    fun onCover(u: Float, v: Float): Offset = Offset(
        spineBackTop.x + u * cover * depthX,
        spineBackTop.y + u * cover * depthY + v * height,
    )
    val titleLayout = measurer.measure(
        text = book.title,
        style = TextStyle(fontSize = (cover * 0.13f / density).sp, color = Color(0xFFFBF8F1)),
    )
    drawText(titleLayout, topLeft = onCover(0.16f, 0.16f))
    val subLayout = measurer.measure(
        text = book.subtitle,
        style = TextStyle(fontSize = (cover * 0.062f / density).sp, color = Color(0xCCFBF8F1)),
    )
    drawText(subLayout, topLeft = onCover(0.16f, 0.30f))

    // ④ 封面左缘高光：一条细线，模拟纸张/覆膜反光
    drawLine(
        color = Color(0x40FFFFFF),
        start = Offset(spineBackTop.x + 1.5f, spineBackTop.y + 2f),
        end = Offset(spineBackTop.x + 1.5f, spineBackTop.y + height - 2f),
        strokeWidth = 1.5f * density,
    )
}

private fun Color.lighten(amount: Float): Color = Color(
    red = (red + (1f - red) * amount).coerceAtMost(1f),
    green = (green + (1f - green) * amount).coerceAtMost(1f),
    blue = (blue + (1f - blue) * amount).coerceAtMost(1f),
    alpha = alpha,
)

private fun Color.darken(amount: Float): Color = Color(
    red = (red * (1f - amount)).coerceAtLeast(0f),
    green = (green * (1f - amount)).coerceAtLeast(0f),
    blue = (blue * (1f - amount)).coerceAtLeast(0f),
    alpha = alpha,
)
