package app.ideon.ui.components

import androidx.compose.ui.geometry.Offset
import kotlin.math.hypot

data class CameraSnapshot(
    val offsetX: Float,
    val offsetY: Float,
    val zoom: Float,
)

data class PointerSample(
    val id: Long,
    val position: Offset,
)

object MultiTouchCameraMath {

    /**
     * Computes a pinch + two-finger pan step strictly from pointers present in BOTH
     * [prevPointers] and [curPointers]. Any transition frame where pointers are added or
     * removed returns null so the caller resets reference coordinates without jumping.
     */
    fun step(
        prevPointers: Map<Long, Offset>,
        curPointers: List<PointerSample>,
        current: CameraSnapshot,
        canvasWidthPx: Float,
        canvasHeightPx: Float,
        density: Float,
        minZoom: Float,
        maxZoom: Float,
    ): CameraSnapshot? {
        if (curPointers.size < 2 || curPointers.size != prevPointers.size) {
            return null
        }

        var sumPrevX = 0.0
        var sumPrevY = 0.0
        var sumCurX = 0.0
        var sumCurY = 0.0
        var matched = 0

        for (p in curPointers) {
            val prevPos = prevPointers[p.id] ?: return null
            sumPrevX += prevPos.x
            sumPrevY += prevPos.y
            sumCurX += p.position.x
            sumCurY += p.position.y
            matched++
        }
        if (matched < 2) return null

        val prevCentroidX = (sumPrevX / matched).toFloat()
        val prevCentroidY = (sumPrevY / matched).toFloat()
        val curCentroidX = (sumCurX / matched).toFloat()
        val curCentroidY = (sumCurY / matched).toFloat()

        var prevDistSum = 0.0
        var curDistSum = 0.0
        for (p in curPointers) {
            val prevPos = prevPointers.getValue(p.id)
            prevDistSum += hypot(
                (prevPos.x - prevCentroidX).toDouble(),
                (prevPos.y - prevCentroidY).toDouble(),
            )
            curDistSum += hypot(
                (p.position.x - curCentroidX).toDouble(),
                (p.position.y - curCentroidY).toDouble(),
            )
        }

        val prevSpread = (prevDistSum / matched).toFloat()
        val curSpread = (curDistSum / matched).toFloat()
        val minSpreadPx = 18f * density

        val zoomRatio = if (prevSpread > minSpreadPx && curSpread > minSpreadPx) {
            (curSpread / prevSpread).coerceIn(0.75f, 1.35f)
        } else {
            1f
        }

        val oldScale = current.zoom * density
        if (oldScale <= 1e-4f) return null

        val anchorWorldX = current.offsetX + (prevCentroidX - canvasWidthPx * 0.5f) / oldScale
        val anchorWorldY = current.offsetY + (prevCentroidY - canvasHeightPx * 0.5f) / oldScale

        val newZoom = (current.zoom * zoomRatio).coerceIn(minZoom, maxZoom)
        val newScale = newZoom * density

        val newOffsetX = anchorWorldX - (curCentroidX - canvasWidthPx * 0.5f) / newScale
        val newOffsetY = anchorWorldY - (curCentroidY - canvasHeightPx * 0.5f) / newScale

        if (!newOffsetX.isFinite() || !newOffsetY.isFinite() || !newZoom.isFinite()) {
            return null
        }
        return CameraSnapshot(
            offsetX = newOffsetX,
            offsetY = newOffsetY,
            zoom = newZoom,
        )
    }
}
