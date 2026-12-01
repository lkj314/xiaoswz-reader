package com.xiaoswz.reader.ui.shelf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** 书架条目（从 BookEntity 映射而来，屏蔽数据层细节） */
data class ShelfBook(
    val slug: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val progress: Int,
    val hasUpdate: Boolean,
)

/**
 * 立体书架（0.23.0）。
 *
 * 一行紧贴的书墙：只露书脊与顶部切口，被选中的那本向前滑出、露出真实封面。
 * 点击非焦点本 = 移到它；点击焦点本 = 进详情；长按 = 状态菜单（由调用方处理）。
 */
@Composable
fun ShelfBookRow(
    books: List<ShelfBook>,
    onOpenDetail: (String) -> Unit,
    onLongPress: (ShelfBook) -> Unit,
    modifier: Modifier = Modifier,
    initialIndex: Int = 0,
    /** 当前选中本变化时上报（书架页用它显示书名/进度与页码） */
    onFocusChange: (Int) -> Unit = {},
    /** 外部「上一本 / 下一本」指令：每递增一次执行一次，方向由 stepDirection 决定 */
    stepCommand: Int = 0,
    stepDirection: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val focus = remember { Animatable(initialIndex.coerceIn(0, (books.size - 1).coerceAtLeast(0)).toFloat()) }
    val covers = remember { mutableStateMapOf<String, ImageBitmap>() }

    // 选中本用 slug 记账，而不是下标：
    // 书架按 lastReadAt 排序，读完一本书回来顺序就变了；筛选切换还会让列表变短。
    // 只记下标的后果是「焦点跳到别的书」或「列表变短后整排空白」。
    // rememberSaveable：进详情再返回时，书架不该跳回第一本
    var selectedSlug by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(books.getOrNull(initialIndex)?.slug)
    }

    fun select(index: Int) {
        val safe = index.coerceIn(0, (books.size - 1).coerceAtLeast(0))
        scope.launch {
            focus.animateTo(safe.toFloat(), tween(220))
            selectedSlug = books.getOrNull(safe)?.slug
        }
    }

    LaunchedEffect(books.map { it.slug }) {
        if (books.isEmpty()) return@LaunchedEffect
        val target = books.indexOfFirst { it.slug == selectedSlug }
        if (target >= 0) {
            if (focus.value.roundToInt() != target) focus.snapTo(target.toFloat())
        } else {
            val safe = focus.value.coerceIn(0f, (books.size - 1).toFloat())
            focus.snapTo(safe)
            selectedSlug = books.getOrNull(safe.roundToInt())?.slug
        }
    }

    // 把当前焦点（拖动时逐帧变化）报给书架页，用于书名条与页码
    LaunchedEffect(focus) {
        snapshotFlow { focus.value.roundToInt() }
            .distinctUntilChanged()
            .collect { idx ->
                if (books.isNotEmpty()) onFocusChange(idx.coerceIn(0, books.size - 1))
            }
    }

    // 外部「上一本 / 下一本」：用递增的 command 触发，避免把 select 暴露出去
    LaunchedEffect(stepCommand) {
        if (stepCommand > 0 && stepDirection != 0 && books.isNotEmpty()) {
            select(focus.value.roundToInt() + stepDirection)
        }
    }

    // 封面：按 slug 懒加载，加载失败就退回纯色书脊，不影响书架可用
    LaunchedEffect(books.map { it.slug to it.coverUrl }) {
        val loader = context.imageLoader
        books.forEach { book ->
            val url = book.coverUrl?.takeIf { it.isNotBlank() } ?: return@forEach
            if (covers.containsKey(book.slug)) return@forEach
            val bitmap = if (url.startsWith("data:", ignoreCase = true)) {
                decodeDataUri(url)
            } else {
                runCatching {
                    val result = loader.execute(
                        ImageRequest.Builder(context)
                            .data(url)
                            .size(360)
                            .build(),
                    )
                    ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                }.getOrNull()
            } ?: return@forEach
            covers[book.slug] = bitmap.asImageBitmap()
        }
    }

    Canvas(
        modifier = modifier
            .pointerInput(books.size) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        select(focus.value.roundToInt())
                    },
                ) { change, dragAmount ->
                    change.consume()
                    val pitchPx = pitchPx(size.width.toFloat(), density)
                    scope.launch { focus.snapTo((focus.value - dragAmount / pitchPx).coerceIn(0f, (books.size - 1).toFloat())) }
                }
            }
            .pointerInput(books, covers.size) {
                detectTapGestures(
                    onTap = { offset ->
                        val idx = hitTest(offset.x, size.width.toFloat(), density, focus.value, books.size)
                        if (idx == null) return@detectTapGestures
                        if (idx == focus.value.roundToInt()) {
                            books.getOrNull(idx)?.let { onOpenDetail(it.slug) }
                        } else {
                            select(idx)
                        }
                    },
                    onLongPress = { offset ->
                        val idx = hitTest(offset.x, size.width.toFloat(), density, focus.value, books.size)
                        books.getOrNull(idx ?: -1)?.let(onLongPress)
                    },
                )
            },
    ) {
        drawShelfBooks(books, covers, focus.value, measurer)
    }
}

private fun pitchPx(widthPx: Float, density: Float): Float {
    val viewportDp = (widthPx / density).coerceAtMost(ShelfGeometry.MAX_VIEWPORT_WIDTH)
    return ShelfGeometry.pitchFor(viewportDp) * density
}

/** 命中测试：按书脊的落点找最近的一本 */
private fun hitTest(x: Float, widthPx: Float, density: Float, focus: Float, count: Int): Int? {
    if (count == 0) return null
    val viewportDp = (widthPx / density).coerceAtMost(ShelfGeometry.MAX_VIEWPORT_WIDTH)
    val spine = ShelfGeometry.spineFor(viewportDp) * density
    val pitch = ShelfGeometry.pitchFor(viewportDp) * density
    val cover = ShelfGeometry.coverFor(viewportDp) * density
    val foot = (ShelfGeometry.footprint(ShelfGeometry.spineFor(viewportDp), ShelfGeometry.coverFor(viewportDp))) * density
    val startX = widthPx / 2f - foot / 2f
    var best: Int? = null
    var bestDist = Float.MAX_VALUE
    for (i in 0 until count) {
        val dist = i - focus
        if (abs(dist) > 6.2f) continue
        val weight = (1f - abs(dist)).coerceIn(0f, 1f)
        val originX = ShelfGeometry.origin(ShelfGeometry.coverFor(viewportDp), ShelfGeometry.bodyHeight(ShelfGeometry.coverFor(viewportDp)), weight).x * density
        val bookLeft = startX + dist * pitch + originX
        // 判定区间：整本足迹（书脊 + 封面在屏幕上的投影），
        // 之前只算到一半，点封面右侧会没反应——这是"点了没动静"的直接原因。
        val bookRight = bookLeft + spine + cover * ShelfGeometry.DEPTH_X
        val center = (bookLeft + bookRight) / 2f
        if (x in bookLeft..bookRight) {
            val d = abs(x - center)
            if (d < bestDist) { bestDist = d; best = i }
        }
    }
    return best
}

private fun DrawScope.drawShelfBooks(
    books: List<ShelfBook>,
    covers: Map<String, ImageBitmap>,
    focus: Float,
    measurer: TextMeasurer,
) {
    if (books.isEmpty()) return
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

    // 书架舞台：原版把书架当作约 440dp 高的「物理书柜」（rowHeight = baseY + 书高 + 60），
    // 而不是撑满全屏。这里让舞台在可用高度内垂直居中。
    // 之前把 baseY 当成「中心偏移」又叠在 0.46×高度 上，两套基准相加，
    // 书被推到屏幕最底部 —— 就是「书籍在最下面而不是中间」的直接原因。
    // 舞台原点 = 让【书本身】在可用高度里垂直居中。
    // 不能直接居中 rowHeight：baseY 里有 60% 书高的上方余量（留给弧形起伏），
    // 居中的话整排书会整体偏下（书顶 283dp / 书底 486dp，页面中心 363dp）。
    // 允许为负：极矮的视口里让书上下均匀溢出、由外层裁剪，好过把书顶到最底下。
    val bookTop = (size.height - heightDp * d) / 2f
    val stageTop = bookTop - ShelfGeometry.baseY(coverDp, heightDp) * d

    // 远 → 近；焦点本最后画，保证它压住邻居
    val order = books.indices.sortedWith(
        compareBy({ if (abs(it - focus) < 0.5f) 1 else 0 }, { it }),
    )

    // 落点先算一遍：地板与书体必须用同一套坐标，否则书底会与地板错开
    val slots = order.mapNotNull { i ->
        val dist = i - focus
        if (abs(dist) > 6.2f) return@mapNotNull null
        val weight = (1f - abs(dist)).coerceIn(0f, 1f)
        val origin = ShelfGeometry.origin(coverDp, heightDp, weight)
        ShelfSlot(
            index = i,
            x = startX + dist * pitch + origin.x * d,
            // origin.y 本身已经含 baseY（书顶边基准），所以这里不再额外叠加
            y = stageTop + (origin.y + ShelfGeometry.railY(dist)) * d,
            weight = weight,
        )
    }

    // 第一趟：地板。沿深度向量的平行四边形，是「书立在板上」的关键；
    // 只画一条水平线的话，书底（斜的）会与地板错开，整排书看起来像斜插在空中。
    slots.forEach { drawShelfFloor(it.x, it.y, spine, cover, height) }

    // 第二趟：书（远 → 近，焦点本最后画，压住邻居）
    slots.forEach { slot ->
        drawOneBook(
            books[slot.index], covers[books[slot.index].slug],
            slot.x, slot.y, spine, cover, height, slot.weight, measurer,
        )
    }
}

private class ShelfSlot(val index: Int, val x: Float, val y: Float, val weight: Float)

/** 地板：书脊底角出发、沿深度向量延伸的板面，尾部向左下多出一点当作板厚 */
private fun DrawScope.drawShelfFloor(
    ox: Float,
    oy: Float,
    spine: Float,
    cover: Float,
    height: Float,
) {
    val dx = ShelfGeometry.DEPTH_X
    val dy = ShelfGeometry.DEPTH_Y
    val baseY = oy + height
    val tail = 9f * density
    val front = Offset(ox + 1.5f, baseY + 1.5f)
    val floor = Path().apply {
        moveTo(ox, baseY)
        lineTo(front.x, front.y)
        lineTo(front.x + cover * dx, front.y + cover * dy)
        lineTo(ox + cover * dx, baseY + cover * dy)
        lineTo(ox + cover * dx - tail, baseY + cover * dy + tail)
        lineTo(ox - tail, baseY + tail)
        close()
    }
    drawPath(
        floor,
        Brush.linearGradient(
            colors = listOf(Color(0x1F8A806B), Color(0x0A8A806B)),
            start = Offset(ox + cover * dx, baseY + cover * dy),
            end = Offset(ox, baseY + tail),
        ),
    )
}

private fun DrawScope.drawOneBook(
    book: ShelfBook,
    coverBitmap: ImageBitmap?,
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
    val spineBottom = Offset(spineTop.x, spineTop.y + height)

    // 接地阴影：整体压到书底下方一点点（原实现与书底面完全重合，被书盖住等于没画）
    val sink = 7f * density
    val shadow = Path().apply {
        moveTo(spineBottom.x, spineBottom.y + sink)
        lineTo(spineBackTop.x, spineBackTop.y + height + sink)
        lineTo(coverBackBottom.x, coverBackBottom.y + sink)
        lineTo(
            coverBackBottom.x - spine,
            coverBackBottom.y - spine * 0.10f + sink,
        )
        close()
    }
    drawPath(shadow, Color(0x1A000000))

    // 顶面（书页切口）
    val top = Path().apply {
        moveTo(spineTop.x, spineTop.y)
        lineTo(spineBackTop.x, spineBackTop.y)
        lineTo(coverBackTop.x, coverBackTop.y)
        lineTo(coverBackTop.x - spine, coverBackTop.y - spine * 0.10f)
        close()
    }
    drawPath(
        top,
        Brush.linearGradient(
            colors = listOf(Color(0xFFF3EDDF), Color(0xFFDED5C2)),
            start = spineTop,
            end = coverBackTop,
        ),
    )

    // 书脊（深色，可上书名）
    val spinePath = Path().apply {
        moveTo(spineTop.x, spineTop.y)
        lineTo(spineBackTop.x, spineBackTop.y)
        lineTo(spineBackTop.x, spineBackTop.y + height)
        lineTo(spineTop.x, spineTop.y + height)
        close()
    }
    val accent = accentColorOf(book.slug)
    drawPath(
        spinePath,
        Brush.horizontalGradient(
            colors = listOf(accent.darken(0.10f), accent.darken(0.42f)),
            startX = spineTop.x,
            endX = spineBackTop.x,
        ),
    )

    // 封面：有图就贴图（透视映射），没图就用纯色
    val coverPath = Path().apply {
        moveTo(spineBackTop.x, spineBackTop.y)
        lineTo(coverBackTop.x, coverBackTop.y)
        lineTo(coverBackBottom.x, coverBackBottom.y)
        lineTo(spineBackTop.x, spineBackTop.y + height)
        close()
    }
    if (coverBitmap != null) {
        drawBitmapOnQuad(coverBitmap, spineBackTop, coverBackTop, coverBackBottom, Offset(spineBackTop.x, spineBackTop.y + height))
        drawPath(coverPath, Color(0x14000000))
    } else {
        drawPath(
            coverPath,
            Brush.linearGradient(
                colors = listOf(accent.lighten(0.18f), accent.darken(0.18f)),
                start = spineBackTop,
                end = coverBackBottom,
            ),
        )
    }

    // 书脊上竖排书名
    val spineFontSp = (spine * 0.50f / density).sp
    if (spineFontSp.value >= 5f) {
        val layout = measurer.measure(
            text = book.title,
            style = TextStyle(fontSize = spineFontSp, color = Color(0xFFF7F2E6)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        rotate(90f, Offset(ox + spine * 0.5f, oy + height * 0.5f)) {
            drawText(
                layout,
                topLeft = Offset(
                    ox + spine * 0.5f - layout.size.width * 0.5f,
                    oy + height * 0.5f - layout.size.height * 0.5f,
                ),
            )
        }
    }

    // 进度：书脊底部一小段亮条
    if (book.progress > 0) {
        val barBottom = oy + height - 6f * density
        val barHeight = 3f * density
        val barWidth = spine * 0.7f
        drawRect(
            color = Color(0x33FFFFFF),
            topLeft = Offset(ox + spine * 0.15f, barBottom - barHeight),
            size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
        )
        drawRect(
            color = Color(0xCC8CE3C8),
            topLeft = Offset(ox + spine * 0.15f, barBottom - barHeight),
            size = androidx.compose.ui.geometry.Size(barWidth * (book.progress / 100f), barHeight),
        )
    }

    // 有更新：书脊顶端一颗小点
    if (book.hasUpdate) {
        drawCircle(
            color = Color(0xFFE0574F),
            radius = 3f * density,
            center = Offset(ox + spine * 0.5f, oy + 8f * density),
        )
    }
}

/** 把位图贴到任意四边形上（透视/平行四边形映射），用于封面 */
private fun DrawScope.drawBitmapOnQuad(
    bitmap: ImageBitmap,
    p0: Offset,
    p1: Offset,
    p2: Offset,
    p3: Offset,
) {
    val native = drawContext.canvas.nativeCanvas
    val bmp: Bitmap = bitmap.asAndroidBitmap()
    val w = bmp.width.toFloat()
    val h = bmp.height.toFloat()
    val src = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h)
    val dst = floatArrayOf(p0.x, p0.y, p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)
    val matrix = android.graphics.Matrix()
    if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return
    val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG,
    )
    native.save()
    native.concat(matrix)
    native.drawBitmap(bmp, 0f, 0f, paint)
    native.restore()
}

/** 没有封面时的书脊配色：按 slug 稳定取色，避免每次刷新变色 */
private fun accentColorOf(slug: String): Color {
    val palette = listOf(
        Color(0xFF3E5C76), Color(0xFF6B4E71), Color(0xFF2F6D63),
        Color(0xFF8A5A44), Color(0xFF4A4E8C), Color(0xFF5A6B4F),
        Color(0xFF7A4A55), Color(0xFF4E6178),
    )
    val idx = (slug.hashCode() and 0x7fffffff) % palette.size
    return palette[idx]
}

internal fun Color.lighten(amount: Float): Color = Color(
    red = (red + (1f - red) * amount).coerceAtMost(1f),
    green = (green + (1f - green) * amount).coerceAtMost(1f),
    blue = (blue + (1f - blue) * amount).coerceAtMost(1f),
    alpha = alpha,
)

internal fun Color.darken(amount: Float): Color = Color(
    red = (red * (1f - amount)).coerceAtLeast(0f),
    green = (green * (1f - amount)).coerceAtLeast(0f),
    blue = (blue * (1f - amount)).coerceAtLeast(0f),
    alpha = alpha,
)

/** data:image/...;base64,... 封面：Coil 2 不认 data URI，这里自己解（限制尺寸防大图 OOM） */
private fun decodeDataUri(uri: String): Bitmap? = runCatching {
    val comma = uri.indexOf(',')
    if (comma < 0) return null
    if (!uri.substring(0, comma).contains("base64", ignoreCase = true)) return null
    val bytes = Base64.decode(uri.substring(comma + 1), Base64.DEFAULT)
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    var sample = 1
    while (opts.outWidth / sample > 512) sample *= 2
    BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}.getOrNull()
