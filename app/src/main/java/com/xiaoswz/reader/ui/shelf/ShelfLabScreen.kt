package com.xiaoswz.reader.ui.shelf

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import com.xiaoswz.reader.ui.components.AppTopBar
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 立体书架样张（0.22.5 · 实验路由 shelf-lab）。
 *
 * 几何与排版参数直接沿用 Wenku8_Flutter（GPL-2.0）的方案，见根目录 NOTICE.md：
 *   · 统一深度向量 depthX=0.66 / depthY=-0.30；
 *   · 书脊 spine = clamp(视口宽×0.043, 14, 18)，步距 pitch = spine + 11 —— **书是紧贴成墙的**；
 *   · 书页深度 cover = clamp(视口宽×0.32, 100, 128)，书体高 = (cover-20)×166/118+54；
 *   · 弧形排布 railY(d) = d×2.5 + d²×0.45；
 *   · 聚焦书本按 origin(cover, height, weight) 被"抽出"并抬起，露出封面。
 *
 * 上一版（0.22.4）错在把 pitch 做成了 ~180dp，书变成一排孤立薄板，书架密度和纵深都没了；
 * 这一版回到"书脊紧贴 + 只露出顶面 + 聚焦本抽出"的原生书架观感。
 */

private object ShelfGeometry {
    const val DEPTH_X = 0.66f
    const val DEPTH_Y = -0.30f
    const val ROW_STEP = 2.5f
    const val MAX_VIEWPORT_WIDTH = 520f

    /** 书脊厚度（dp） */
    fun spineFor(viewportWidth: Float): Float =
        (viewportWidth * 0.043f).coerceIn(14f, 18f)

    /** 相邻书步距（dp）：书脊 + 11 —— 比书脊略宽，正好贴紧 */
    fun pitchFor(viewportWidth: Float): Float = spineFor(viewportWidth) + 11f

    /** 书页深度（dp） */
    fun coverFor(viewportWidth: Float): Float =
        (viewportWidth * 0.32f).coerceIn(100f, 128f)

    /** 书体高度（dp） */
    fun bodyHeight(cover: Float): Float = (cover - 20f) * 166f / 118f + 54f

    /** 单本水平足迹 */
    fun footprint(spine: Float, cover: Float): Float = spine + cover * DEPTH_X

    /** 抽出距离 */
    fun pullDistance(cover: Float): Float = cover * 0.84f

    /** 基线：书顶相对场景顶部的 y */
    fun baseY(cover: Float, height: Float): Float =
        -cover * DEPTH_Y + height * 0.60f + 12f

    /** 弧形：离焦点越远，书越往下沉 */
    fun railY(distance: Float): Float {
        val d = distance.coerceIn(-7f, 7f)
        return d * ROW_STEP + d * d * 0.45f
    }

    /** 聚焦书本的抽出位移：weight 越大越向左前、越向上抬 */
    fun origin(cover: Float, height: Float, weight: Float): Offset {
        val pull = pullDistance(cover) * weight * (1.24f - 0.24f * weight)
        val lift = weight * weight * (3f - 2f * weight)
        return Offset(
            -pull * DEPTH_X,
            // 原公式的 lift 系数在整屏尺度上会把书抬离书架约 90dp（像飞起来），
            // 这里压到 0.10：被选中的书应当向前滑出，而不是悬浮。
            baseY(cover, height) - pull * DEPTH_Y - height * 0.10f * lift,
        )
    }
}

private data class LabBook(val title: String, val volume: String, val base: Color)

private val LAB_BOOKS = listOf(
    LabBook("抢救民国", "卷一", Color(0xFF3E5C76)),
    LabBook("长夜将明", "卷二", Color(0xFF6B4E71)),
    LabBook("潮汐纪年", "卷一", Color(0xFF2F6D63)),
    LabBook("孤舟渡口", "卷三", Color(0xFF8A5A44)),
    LabBook("星屑手记", "番外", Color(0xFF4A4E8C)),
    LabBook("雾港来信", "卷二", Color(0xFF5A6B4F)),
)

@Composable
fun ShelfLabScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = remember { Animatable(0f) }
    val measurer = rememberTextMeasurer()

    Scaffold(
        topBar = { AppTopBar(title = "立体书架 · 样张", onBack = onBack, showLogo = false) },
        containerColor = Color(0xFFF6F2EA),
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            val currentIndex = focus.value.roundToInt().coerceIn(0, LAB_BOOKS.lastIndex)
            Text(
                "拖动书架 · 当前《${LAB_BOOKS[currentIndex].title}》（共 ${LAB_BOOKS.size} 本 · 样张数据）",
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
                                    focus.animateTo(focus.value.roundToInt().toFloat(), tween(240))
                                }
                            },
                        ) { change, dragAmount ->
                            change.consume()
                            val pitchPx = ShelfGeometry.pitchFor(
                                min(size.width / density, ShelfGeometry.MAX_VIEWPORT_WIDTH),
                            ) * density
                            scope.launch { focus.snapTo(focus.value - dragAmount / pitchPx) }
                        }
                    },
            ) {
                drawShelf(focus.value, measurer)
            }
        }
    }
}

private fun DrawScope.drawShelf(focus: Float, measurer: TextMeasurer) {
    val d = density
    val viewportDp = (size.width / d).coerceAtMost(ShelfGeometry.MAX_VIEWPORT_WIDTH)
    val spineDp = ShelfGeometry.spineFor(viewportDp)
    val coverDp = ShelfGeometry.coverFor(viewportDp)
    val heightDp = ShelfGeometry.bodyHeight(coverDp)
    val spine = spineDp * d
    val pitch = ShelfGeometry.pitchFor(viewportDp) * d
    val cover = coverDp * d
    val height = heightDp * d
    val foot = ShelfGeometry.footprint(spineDp, coverDp) * d
    val startX = size.width / 2f - foot / 2f

    // 远→近：先画两侧，最后画被抽出的焦点本，保证遮挡正确
    val order = LAB_BOOKS.indices.sortedWith(
        compareBy({ if (abs(it - focus) < 0.5f) 1 else 0 }, { it }),
    )

    for (i in order) {
        val dist = i - focus
        if (abs(dist) > 6.2f) continue
        val weight = (1f - abs(dist)).coerceIn(0f, 1f)
        val origin = ShelfGeometry.origin(coverDp, heightDp, weight)
        val x = startX + dist * pitch + origin.x * d
        val y = ShelfGeometry.railY(dist) * d + origin.y * d
        drawBook(LAB_BOOKS[i], x, y, spine, cover, height, weight, measurer)
    }
}

/**
 * 画一本书（书脊朝前、封面向后右延伸）：
 *   地面影 → 顶面 → 书脊 → 封面 → 文字
 */
private fun DrawScope.drawBook(
    book: LabBook,
    ox: Float,
    oy: Float,
    spine: Float,
    cover: Float,
    height: Float,
    weight: Float,
    measurer: TextMeasurer,
) {
    val dx = ShelfGeometry.DEPTH_X
    val dy = ShelfGeometry.DEPTH_Y

    val spineTop = Offset(ox, oy)
    val spineBackTop = Offset(ox + spine, oy + spine * 0.10f)
    val coverBackTop = Offset(spineBackTop.x + cover * dx, spineBackTop.y + cover * dy)
    val coverBackBottom = Offset(coverBackTop.x, coverBackTop.y + height)

    // ① 地面影：沿深度方向的平行四边形，像书压在架上
    val shadowPath = Path().apply {
        moveTo(spineTop.x, spineTop.y + height)
        lineTo(spineBackTop.x, spineBackTop.y + height)
        lineTo(coverBackBottom.x, coverBackBottom.y)
        lineTo(coverBackBottom.x - spine, coverBackBottom.y - spine * 0.10f)
        close()
    }
    drawPath(shadowPath, Color(0x14000000))

    // ② 顶面（书页切口）：最亮
    val topPath = Path().apply {
        moveTo(spineTop.x, spineTop.y)
        lineTo(spineBackTop.x, spineBackTop.y)
        lineTo(coverBackTop.x, coverBackTop.y)
        lineTo(coverBackTop.x - spine, coverBackTop.y - spine * 0.10f)
        close()
    }
    drawPath(
        path = topPath,
        brush = Brush.linearGradient(
            colors = listOf(book.base.lighten(0.42f), book.base.lighten(0.22f)),
            start = spineTop,
            end = coverBackTop,
        ),
    )

    // ③ 书脊：最暗，是"书墙"的主体
    val spinePath = Path().apply {
        moveTo(spineTop.x, spineTop.y)
        lineTo(spineBackTop.x, spineBackTop.y)
        lineTo(spineBackTop.x, spineBackTop.y + height)
        lineTo(spineTop.x, spineTop.y + height)
        close()
    }
    drawPath(
        path = spinePath,
        brush = Brush.horizontalGradient(
            colors = listOf(book.base.darken(0.18f), book.base.darken(0.44f)),
            startX = spineTop.x,
            endX = spineBackTop.x,
        ),
    )

    // ④ 封面：平时大多被右邻遮住，抽出后才露出来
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
            colors = listOf(book.base.lighten(0.16f), book.base.darken(0.16f)),
            start = spineBackTop,
            end = coverBackBottom,
        ),
    )

    // ⑤ 书脊竖排书名（书墙上唯一常驻的文字）
    val spineFontSp = (spine * 0.52f / density).sp
    if (spineFontSp.value >= 5f) {
        val layout = measurer.measure(
            text = book.title,
            style = TextStyle(fontSize = spineFontSp, color = Color(0xFFF6F1E4)),
            maxLines = 1,
        )
        rotate(90f, Offset(ox + spine * 0.5f, oy + height * 0.5f)) {
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    ox + spine * 0.5f - layout.size.width * 0.5f,
                    oy + height * 0.5f - layout.size.height * 0.5f,
                ),
            )
        }
    }

    // ⑥ 抽出时在封面写书名与卷次
    if (weight > 0.55f) {
        fun onCover(u: Float, v: Float) = Offset(
            spineBackTop.x + u * cover * dx,
            spineBackTop.y + u * cover * dy + v * height,
        )
        val titleLayout = measurer.measure(
            text = book.title,
            style = TextStyle(fontSize = (cover * 0.13f / density).sp, color = Color(0xFFFBF8F1)),
        )
        drawText(titleLayout, topLeft = onCover(0.14f, 0.18f))
        val volLayout = measurer.measure(
            text = book.volume,
            style = TextStyle(fontSize = (cover * 0.068f / density).sp, color = Color(0xCCFBF8F1)),
        )
        drawText(volLayout, topLeft = onCover(0.14f, 0.32f))
        drawLine(
            color = Color(0x3DFFFFFF),
            start = Offset(spineBackTop.x + 1.2f, spineBackTop.y + 2f),
            end = Offset(spineBackTop.x + 1.2f, spineBackTop.y + height - 2f),
            strokeWidth = 1.4f * density,
        )
    }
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
