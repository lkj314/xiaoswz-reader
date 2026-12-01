package com.xiaoswz.reader.ui.shelf

import androidx.compose.ui.geometry.Offset

/**
 * 立体书架的几何参数。
 *
 * 数值沿用 Wenku8_Flutter（GPL-2.0）的方案，来源说明见根目录 NOTICE.md：
 *   · 统一深度向量 depthX=0.66 / depthY=-0.30，整排书共用同一个透视方向；
 *   · 书脊 clamp(视口宽×0.043, 14, 18)，步距 = 书脊 + 11 —— **书是紧贴成墙的**；
 *   · cover 不是"书宽"，而是**书页深度** clamp(视口宽×0.32, 100, 128)；
 *   · 弧形 railY(d) = d×2.5 + d²×0.45；
 *   · 聚焦本按 origin(cover, height, weight) 抽出（lift 系数取 0.10，原值 0.60 会抬飞）。
 */
internal object ShelfGeometry {
    const val DEPTH_X = 0.66f
    const val DEPTH_Y = -0.30f
    const val ROW_STEP = 2.5f
    const val MAX_VIEWPORT_WIDTH = 520f

    fun spineFor(viewportWidth: Float): Float = (viewportWidth * 0.043f).coerceIn(14f, 18f)

    fun pitchFor(viewportWidth: Float): Float = spineFor(viewportWidth) + 11f

    fun coverFor(viewportWidth: Float): Float = (viewportWidth * 0.32f).coerceIn(100f, 128f)

    fun bodyHeight(cover: Float): Float = (cover - 20f) * 166f / 118f + 54f

    fun footprint(spine: Float, cover: Float): Float = spine + cover * DEPTH_X

    fun pullDistance(cover: Float): Float = cover * 0.84f

    /** 书顶边在「书架舞台」内的基准 y（原版语义：这是顶边，不是中心） */
    fun baseY(cover: Float, height: Float): Float = -cover * DEPTH_Y + height * 0.60f + 12f

    /**
     * 书架舞台的总高度 = 顶边基准 + 书高 + 60（地面与投影的余量）。
     *
     * 原版把书架当作一块**固定高度的物理书柜**（约 440dp），而不是撑满全屏；
     * 页面在它下方接书名/进度条。这正是「书应该居中而不是掉到最下面」的由来：
     * 只要底板高度对了，书自然落在舞台中央。
     */
    fun rowHeight(cover: Float, height: Float): Float = baseY(cover, height) + height + 60f

    fun railY(distance: Float): Float {
        val d = distance.coerceIn(-7f, 7f)
        return d * ROW_STEP + d * d * 0.45f
    }

    /** 抽出位移：weight 越大越向左前、并略微下沉（"滑出来"而不是"飘起来"） */
    fun origin(cover: Float, height: Float, weight: Float): Offset {
        val pull = pullDistance(cover) * weight * (1.24f - 0.24f * weight)
        val lift = weight * weight * (3f - 2f * weight)
        return Offset(
            -pull * DEPTH_X,
            baseY(cover, height) - pull * DEPTH_Y - height * 0.10f * lift,
        )
    }
}
