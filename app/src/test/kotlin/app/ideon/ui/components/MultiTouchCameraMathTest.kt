package app.ideon.ui.components

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MultiTouchCameraMathTest {

    @Test
    fun `pointer count transition frames return null and prevent camera jump`() {
        val current = CameraSnapshot(offsetX = 320f, offsetY = 480f, zoom = 1.0f)

        // Finger 1 was tracked; Finger 2 just touched down across the screen -> must return null
        val onSecondFingerDown = MultiTouchCameraMath.step(
            prevPointers = mapOf(1L to Offset(180f, 1600f)),
            curPointers = listOf(
                PointerSample(1L, Offset(180f, 1600f)),
                PointerSample(2L, Offset(900f, 400f)),
            ),
            current = current,
            canvasWidthPx = 1080f,
            canvasHeightPx = 2400f,
            density = 3f,
            minZoom = 0.14f,
            maxZoom = 2.8f,
        )
        assertNull(onSecondFingerDown)

        // Finger 3 added while 1 and 2 were held -> must return null
        val onThirdFingerDown = MultiTouchCameraMath.step(
            prevPointers = mapOf(1L to Offset(180f, 1600f), 2L to Offset(900f, 400f)),
            curPointers = listOf(
                PointerSample(1L, Offset(180f, 1600f)),
                PointerSample(2L, Offset(900f, 400f)),
                PointerSample(3L, Offset(540f, 900f)),
            ),
            current = current,
            canvasWidthPx = 1080f,
            canvasHeightPx = 2400f,
            density = 3f,
            minZoom = 0.14f,
            maxZoom = 2.8f,
        )
        assertNull(onThirdFingerDown)

        // Pointer ID replaced (lift + different finger down same frame) -> must return null
        val onSwappedId = MultiTouchCameraMath.step(
            prevPointers = mapOf(1L to Offset(180f, 1600f), 2L to Offset(900f, 400f)),
            curPointers = listOf(
                PointerSample(2L, Offset(900f, 400f)),
                PointerSample(4L, Offset(200f, 1500f)),
            ),
            current = current,
            canvasWidthPx = 1080f,
            canvasHeightPx = 2400f,
            density = 3f,
            minZoom = 0.14f,
            maxZoom = 2.8f,
        )
        assertNull(onSwappedId)
    }

    @Test
    fun `pinch zoom keeps anchor world point locked under finger midpoint`() {
        val w = 1080f
        val h = 2400f
        val density = 3f
        val start = CameraSnapshot(offsetX = 200f, offsetY = -100f, zoom = 1.0f)

        // Asymmetric finger positions centered at (740, 800) with spread 100px
        val prev = mapOf(
            1L to Offset(640f, 800f),
            2L to Offset(840f, 800f),
        )
        // Spread doubles to 200px, midpoint moves slightly to (760, 820) -> 1.25x clamped or 1.35x max step
        val cur = listOf(
            PointerSample(1L, Offset(630f, 820f)),
            PointerSample(2L, Offset(890f, 820f)),
        )

        val next = MultiTouchCameraMath.step(
            prevPointers = prev,
            curPointers = cur,
            current = start,
            canvasWidthPx = w,
            canvasHeightPx = h,
            density = density,
            minZoom = 0.14f,
            maxZoom = 2.8f,
        )
        assertNotNull(next)
        next!!

        // World point under prev midpoint (740, 800) must equal world point under cur midpoint (760, 820)
        val anchorBeforeX = start.offsetX + (740f - w * 0.5f) / (start.zoom * density)
        val anchorBeforeY = start.offsetY + (800f - h * 0.5f) / (start.zoom * density)
        val anchorAfterX = next.offsetX + (760f - w * 0.5f) / (next.zoom * density)
        val anchorAfterY = next.offsetY + (820f - h * 0.5f) / (next.zoom * density)

        assertEquals(1.3f, next.zoom, 0.01f)
        assertEquals(anchorBeforeX, anchorAfterX, 0.01f)
        assertEquals(anchorBeforeY, anchorAfterY, 0.01f)
    }

    @Test
    fun `parallel two-finger movement pans smoothly without altering zoom`() {
        val density = 3f
        val start = CameraSnapshot(offsetX = 100f, offsetY = 50f, zoom = 1.0f)
        val prev = mapOf(
            1L to Offset(300f, 900f),
            2L to Offset(700f, 900f),
        )
        val cur = listOf(
            PointerSample(1L, Offset(360f, 840f)),
            PointerSample(2L, Offset(760f, 840f)),
        )

        val next = MultiTouchCameraMath.step(
            prevPointers = prev,
            curPointers = cur,
            current = start,
            canvasWidthPx = 1080f,
            canvasHeightPx = 2400f,
            density = density,
            minZoom = 0.14f,
            maxZoom = 2.8f,
        )!!

        assertEquals(1.0f, next.zoom, 0.0001f)
        // Dragging fingers +60px right, -60px up moves camera -20 world X, +20 world Y at scale=3
        assertEquals(80f, next.offsetX, 0.01f)
        assertEquals(70f, next.offsetY, 0.01f)
    }
}
