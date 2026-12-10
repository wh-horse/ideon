package app.ideon.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight geometric vector icons drawn directly without pulling in
 * the multi-megabyte material-icons-extended artifact.
 */
object IdeonIcons {
    val Back: ImageVector by lazy {
        icon("Back") {
            strokePath {
                moveTo(15f, 5f)
                lineTo(8f, 12f)
                lineTo(15f, 19f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            strokePath {
                moveTo(12f, 5f)
                lineTo(12f, 19f)
                moveTo(5f, 12f)
                lineTo(19f, 12f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            strokePath {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            strokePath {
                moveTo(10.5f, 4f)
                arcTo(6.5f, 6.5f, 0f, true, true, 10.49f, 4f)
                moveTo(15.3f, 15.3f)
                lineTo(20f, 20f)
            }
        }
    }

    val SelectCursor: ImageVector by lazy {
        icon("Select") {
            strokePath {
                moveTo(6f, 4f)
                lineTo(18f, 11.5f)
                lineTo(12.2f, 13.2f)
                lineTo(9.8f, 19.5f)
                close()
            }
        }
    }

    val PanHand: ImageVector by lazy {
        icon("PanHand") {
            strokePath {
                moveTo(8f, 12f)
                lineTo(8f, 5.5f)
                moveTo(11f, 11.5f)
                lineTo(11f, 4f)
                moveTo(14f, 11.5f)
                lineTo(14f, 5f)
                moveTo(17f, 13f)
                lineTo(17f, 7.5f)
                moveTo(8f, 12f)
                lineTo(6f, 10.5f)
                lineTo(8f, 17f)
                curveTo(9f, 19.5f, 15.5f, 20f, 17f, 16.5f)
                lineTo(17f, 13f)
            }
        }
    }

    val AddNode: ImageVector by lazy {
        icon("AddNode") {
            strokePath {
                moveTo(5f, 6f)
                lineTo(19f, 6f)
                lineTo(19f, 18f)
                lineTo(5f, 18f)
                close()
                moveTo(12f, 9f)
                lineTo(12f, 15f)
                moveTo(9f, 12f)
                lineTo(15f, 12f)
            }
        }
    }

    val ConnectEdge: ImageVector by lazy {
        icon("ConnectEdge") {
            strokePath {
                moveTo(6f, 18f)
                curveTo(6f, 11f, 18f, 13f, 18f, 6f)
                moveTo(14.5f, 6.5f)
                lineTo(18f, 6f)
                lineTo(17.5f, 9.5f)
            }
        }
    }

    val Undo: ImageVector by lazy {
        icon("Undo") {
            strokePath {
                moveTo(9f, 7f)
                lineTo(4.5f, 11f)
                lineTo(9f, 15f)
                moveTo(5f, 11f)
                lineTo(14.5f, 11f)
                curveTo(17.8f, 11f, 19.5f, 13f, 19.5f, 15.5f)
                curveTo(19.5f, 17.5f, 18f, 19f, 15.5f, 19f)
            }
        }
    }

    val Redo: ImageVector by lazy {
        icon("Redo") {
            strokePath {
                moveTo(15f, 7f)
                lineTo(19.5f, 11f)
                lineTo(15f, 15f)
                moveTo(19f, 11f)
                lineTo(9.5f, 11f)
                curveTo(6.2f, 11f, 4.5f, 13f, 4.5f, 15.5f)
                curveTo(4.5f, 17.5f, 6f, 19f, 8.5f, 19f)
            }
        }
    }

    val AutoLayout: ImageVector by lazy {
        icon("AutoLayout") {
            strokePath {
                moveTo(4f, 5f)
                lineTo(10f, 5f)
                lineTo(10f, 9f)
                lineTo(4f, 9f)
                close()
                moveTo(14f, 5f)
                lineTo(20f, 5f)
                lineTo(20f, 9f)
                lineTo(14f, 9f)
                close()
                moveTo(9f, 15f)
                lineTo(15f, 15f)
                lineTo(15f, 19f)
                lineTo(9f, 19f)
                close()
                moveTo(7f, 9f)
                lineTo(11f, 15f)
                moveTo(17f, 9f)
                lineTo(13f, 15f)
            }
        }
    }

    val Minimap: ImageVector by lazy {
        icon("Minimap") {
            strokePath {
                moveTo(4f, 5f)
                lineTo(20f, 5f)
                lineTo(20f, 19f)
                lineTo(4f, 19f)
                close()
                moveTo(11f, 10f)
                lineTo(18f, 10f)
                lineTo(18f, 16f)
                lineTo(11f, 16f)
                close()
            }
        }
    }

    val MoreVertical: ImageVector by lazy {
        icon("More") {
            fillPath {
                moveTo(12f, 5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 5f)
                moveTo(12f, 10.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 10.5f)
                moveTo(12f, 16f)
                arcTo(1.5f, 1.5f, 0f, true, true, 11.99f, 16f)
            }
        }
    }

    val ExportFile: ImageVector by lazy {
        icon("Export") {
            strokePath {
                moveTo(12f, 15f)
                lineTo(12f, 4f)
                moveTo(8f, 8f)
                lineTo(12f, 4f)
                lineTo(16f, 8f)
                moveTo(5f, 14f)
                lineTo(5f, 19f)
                lineTo(19f, 19f)
                lineTo(19f, 14f)
            }
        }
    }

    val ImportFile: ImageVector by lazy {
        icon("Import") {
            strokePath {
                moveTo(12f, 4f)
                lineTo(12f, 15f)
                moveTo(8f, 11f)
                lineTo(12f, 15f)
                lineTo(16f, 11f)
                moveTo(5f, 14f)
                lineTo(5f, 19f)
                lineTo(19f, 19f)
                lineTo(19f, 14f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            strokePath {
                moveTo(5f, 12.5f)
                lineTo(9.5f, 17f)
                lineTo(19f, 7f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        icon("Trash") {
            strokePath {
                moveTo(4f, 7f)
                lineTo(20f, 7f)
                moveTo(9f, 7f)
                lineTo(9f, 4.5f)
                lineTo(15f, 4.5f)
                lineTo(15f, 7f)
                moveTo(6.5f, 7f)
                lineTo(7.5f, 19.5f)
                lineTo(16.5f, 19.5f)
                lineTo(17.5f, 7f)
            }
        }
    }

    val FitScreen: ImageVector by lazy {
        icon("FitScreen") {
            strokePath {
                moveTo(4f, 8.5f)
                lineTo(4f, 4f)
                lineTo(8.5f, 4f)
                moveTo(15.5f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 8.5f)
                moveTo(20f, 15.5f)
                lineTo(20f, 20f)
                lineTo(15.5f, 20f)
                moveTo(8.5f, 20f)
                lineTo(4f, 20f)
                lineTo(4f, 15.5f)
            }
        }
    }

    val GroupBox: ImageVector by lazy {
        icon("GroupBox") {
            strokePath {
                moveTo(4f, 6f)
                lineTo(10f, 6f)
                lineTo(12f, 8f)
                lineTo(20f, 8f)
                lineTo(20f, 19f)
                lineTo(4f, 19f)
                close()
            }
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            strokePath {
                moveTo(6f, 14f)
                lineTo(12f, 8f)
                lineTo(18f, 14f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            strokePath {
                moveTo(6f, 10f)
                lineTo(12f, 16f)
                lineTo(18f, 10f)
            }
        }
    }

    val OpenPage: ImageVector by lazy {
        icon("OpenPage") {
            strokePath {
                moveTo(6f, 4f)
                lineTo(14.5f, 4f)
                lineTo(18f, 7.5f)
                lineTo(18f, 20f)
                lineTo(6f, 20f)
                close()
                moveTo(9.5f, 11f)
                lineTo(14.5f, 11f)
                moveTo(9.5f, 15f)
                lineTo(14.5f, 15f)
            }
        }
    }

    val CopyBranch: ImageVector by lazy {
        icon("CopyBranch") {
            strokePath {
                moveTo(8f, 6f)
                lineTo(18f, 6f)
                lineTo(18f, 16f)
                lineTo(8f, 16f)
                close()
                moveTo(5f, 10f)
                lineTo(5f, 19f)
                lineTo(14f, 19f)
            }
        }
    }

    // Sketch & Page Editor icons
    val BrushPen: ImageVector by lazy {
        icon("BrushPen") {
            strokePath {
                moveTo(15.5f, 4.5f)
                lineTo(19.5f, 8.5f)
                lineTo(9f, 19f)
                lineTo(4.5f, 19.5f)
                lineTo(5f, 15f)
                close()
                moveTo(13f, 7f)
                lineTo(17f, 11f)
            }
        }
    }

    val ShapesTool: ImageVector by lazy {
        icon("ShapesTool") {
            strokePath {
                moveTo(4f, 4.5f)
                lineTo(12f, 4.5f)
                lineTo(12f, 12.5f)
                lineTo(4f, 12.5f)
                close()
                moveTo(14.5f, 11f)
                arcTo(4.5f, 4.5f, 0f, true, true, 14.49f, 11f)
            }
        }
    }

    val TextTool: ImageVector by lazy {
        icon("TextTool") {
            strokePath {
                moveTo(5f, 6f)
                lineTo(19f, 6f)
                moveTo(12f, 6f)
                lineTo(12f, 19f)
                moveTo(9f, 19f)
                lineTo(15f, 19f)
            }
        }
    }

    val ImageAdd: ImageVector by lazy {
        icon("ImageAdd") {
            strokePath {
                moveTo(4f, 5f)
                lineTo(20f, 5f)
                lineTo(20f, 19f)
                lineTo(4f, 19f)
                close()
                moveTo(5f, 16f)
                lineTo(10f, 11.5f)
                lineTo(14f, 15f)
                lineTo(16.5f, 12.5f)
                lineTo(19.5f, 16f)
            }
        }
    }

    val Eraser: ImageVector by lazy {
        icon("Eraser") {
            strokePath {
                moveTo(6f, 15f)
                lineTo(14.5f, 6.5f)
                lineTo(19.5f, 11.5f)
                lineTo(12.5f, 18.5f)
                lineTo(7.5f, 18.5f)
                close()
                moveTo(12f, 18.5f)
                lineTo(20f, 18.5f)
            }
        }
    }

    val Layers: ImageVector by lazy {
        icon("Layers") {
            strokePath {
                moveTo(12f, 4f)
                lineTo(20f, 8.5f)
                lineTo(12f, 13f)
                lineTo(4f, 8.5f)
                close()
                moveTo(4f, 12.5f)
                lineTo(12f, 17f)
                lineTo(20f, 12.5f)
                moveTo(4f, 16f)
                lineTo(12f, 20.5f)
                lineTo(20f, 16f)
            }
        }
    }

    val BulletList: ImageVector by lazy {
        icon("BulletList") {
            strokePath {
                moveTo(9f, 7f)
                lineTo(19f, 7f)
                moveTo(9f, 12f)
                lineTo(19f, 12f)
                moveTo(9f, 17f)
                lineTo(19f, 17f)
            }
            fillPath {
                moveTo(5f, 7f)
                arcTo(1.2f, 1.2f, 0f, true, true, 4.99f, 7f)
                moveTo(5f, 12f)
                arcTo(1.2f, 1.2f, 0f, true, true, 4.99f, 12f)
                moveTo(5f, 17f)
                arcTo(1.2f, 1.2f, 0f, true, true, 4.99f, 17f)
            }
        }
    }

    val ChecklistBox: ImageVector by lazy {
        icon("ChecklistBox") {
            strokePath {
                moveTo(4.5f, 6.5f)
                lineTo(6.5f, 8.5f)
                lineTo(9.5f, 5f)
                moveTo(12f, 7f)
                lineTo(19.5f, 7f)
                moveTo(4.5f, 12f)
                lineTo(8.5f, 12f)
                lineTo(8.5f, 16f)
                lineTo(4.5f, 16f)
                close()
                moveTo(12f, 14f)
                lineTo(19.5f, 14f)
            }
        }
    }

    val CodeBraces: ImageVector by lazy {
        icon("CodeBraces") {
            strokePath {
                moveTo(8.5f, 7f)
                lineTo(4f, 12f)
                lineTo(8.5f, 17f)
                moveTo(15.5f, 7f)
                lineTo(20f, 12f)
                lineTo(15.5f, 17f)
                moveTo(13f, 6f)
                lineTo(11f, 18f)
            }
        }
    }

    val Eye: ImageVector by lazy {
        icon("Eye") {
            strokePath {
                moveTo(3f, 12f)
                curveTo(6.5f, 6.5f, 17.5f, 6.5f, 21f, 12f)
                curveTo(17.5f, 17.5f, 6.5f, 17.5f, 3f, 12f)
                moveTo(12f, 10f)
                arcTo(2f, 2f, 0f, true, true, 11.99f, 10f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            strokePath {
                moveTo(6f, 11f)
                lineTo(18f, 11f)
                lineTo(18f, 19.5f)
                lineTo(6f, 19.5f)
                close()
                moveTo(8.5f, 11f)
                lineTo(8.5f, 8f)
                curveTo(8.5f, 5.8f, 15.5f, 5.8f, 15.5f, 8f)
                lineTo(15.5f, 11f)
            }
        }
    }

    val AppUpdate: ImageVector by lazy {
        icon("AppUpdate") {
            strokePath {
                moveTo(17.3f, 6.7f)
                arcTo(7.5f, 7.5f, 0f, true, false, 17.3f, 17.3f)
                moveTo(12f, 8.5f)
                lineTo(12f, 15.5f)
                moveTo(9.5f, 13f)
                lineTo(12f, 15.5f)
                lineTo(14.5f, 13f)
            }
        }
    }

    private inline fun icon(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    private inline fun ImageVector.Builder.strokePath(
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 1.85f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    private inline fun ImageVector.Builder.fillPath(
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = SolidColor(Color.White),
            pathBuilder = block,
        )
    }
}
