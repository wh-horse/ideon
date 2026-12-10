package app.ideon.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Non-destructive layered Sketch model stored inside `.ideon` (`sketches/<id>.json`)
 * and local SQLite storage.
 */
@Serializable
data class SketchDocument(
    val id: String = IdeonIds.sketchId(),
    val title: String,
    val width: Float = 1200f,
    val height: Float = 800f,
    val layers: List<SketchLayer> = emptyList(),
    val updatedAtMs: Long = 0L,
) {
    val totalObjectCount: Int
        get() = layers.sumOf { it.objects.size }
}

@Serializable
data class SketchLayer(
    val id: String = IdeonIds.itemId(),
    val name: String = "Слой 1",
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1f,
    val objects: List<SketchObject> = emptyList(),
)

@Serializable
data class SketchPoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1f,
)

@Serializable
sealed interface SketchObject {
    val id: String

    @Serializable
    @SerialName("stroke")
    data class Stroke(
        override val id: String = IdeonIds.itemId(),
        val points: List<SketchPoint>,
        val colorHex: String = "#B6C4FF",
        val strokeWidth: Float = 4f,
    ) : SketchObject

    @Serializable
    @SerialName("shape")
    data class Shape(
        override val id: String = IdeonIds.itemId(),
        val kind: String = "rect",
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val strokeHex: String = "#B6C4FF",
        val fillHex: String? = null,
        val strokeWidth: Float = 3f,
    ) : SketchObject

    @Serializable
    @SerialName("arrow")
    data class Arrow(
        override val id: String = IdeonIds.itemId(),
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val colorHex: String = "#83B6A2",
        val label: String = "",
        val strokeWidth: Float = 3f,
        val targetObjectId: String? = null,
        val curved: Boolean = false,
        val controlX: Float? = null,
        val controlY: Float? = null,
    ) : SketchObject

    @Serializable
    @SerialName("text")
    data class TextLabel(
        override val id: String = IdeonIds.itemId(),
        val x: Float,
        val y: Float,
        val text: String,
        val colorHex: String = "#ECEFF6",
        val fontSizeSp: Float = 18f,
        val bold: Boolean = false,
        val targetObjectId: String? = null,
    ) : SketchObject

    @Serializable
    @SerialName("image_ref")
    data class ImageRef(
        override val id: String = IdeonIds.itemId(),
        val assetId: String,
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val locked: Boolean = false,
    ) : SketchObject
}
