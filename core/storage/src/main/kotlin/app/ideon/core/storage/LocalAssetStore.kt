package app.ideon.core.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.ideon.core.format.BinaryAsset
import app.ideon.core.format.IcfAssetEntry
import app.ideon.core.format.IdeonPackageCodec
import app.ideon.core.model.CanvasProject
import app.ideon.core.model.ImageBlock
import app.ideon.core.model.SketchObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class ImportedAssetInfo(
    val entry: IcfAssetEntry,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Stores binary image assets per project on disk with SHA-256 deduplication
 * and bounded max dimensions so memory usage and `.ideon` archives stay lean.
 */
class LocalAssetStore(context: Context) {
    private val rootDir = File(context.applicationContext.filesDir, "ideon_assets").apply { mkdirs() }

    fun projectDir(projectId: String): File = File(rootDir, projectId).apply { mkdirs() }

    fun importImage(projectId: String, inputStream: InputStream): ImportedAssetInfo {
        val rawBytes = inputStream.use { it.readBytes() }
        val (normalizedBytes, widthPx, heightPx) = downscaleAndCompress(rawBytes)
        val hash = IdeonPackageCodec.sha256Hex(normalizedBytes)
        val shortHash = hash.take(16)
        val assetId = "ast_$shortHash"
        val fileName = "$assetId.jpg"
        val outFile = File(projectDir(projectId), fileName)
        if (!outFile.exists()) {
            outFile.writeBytes(normalizedBytes)
        }
        val entry = IcfAssetEntry(
            id = assetId,
            fileName = fileName,
            mimeType = "image/jpeg",
            sha256 = hash,
            sizeBytes = outFile.length(),
        )
        return ImportedAssetInfo(entry, widthPx, heightPx)
    }

    fun writeImportedAssets(projectId: String, assets: Map<String, BinaryAsset>) {
        val dir = projectDir(projectId)
        for ((_, asset) in assets) {
            val target = File(dir, asset.entry.fileName)
            if (!target.exists()) {
                target.writeBytes(asset.bytes)
            }
        }
    }

    fun collectReferencedAssets(project: CanvasProject): Map<String, BinaryAsset> {
        val referencedIds = HashSet<String>()
        for (node in project.graph.nodes) {
            for (block in node.document.blocks) {
                if (block is ImageBlock) referencedIds += block.assetId
            }
        }
        for ((_, sketch) in project.sketches) {
            for (layer in sketch.layers) {
                for (obj in layer.objects) {
                    if (obj is SketchObject.ImageRef && !obj.assetId.startsWith("demo_")) {
                        referencedIds += obj.assetId
                    }
                }
            }
        }
        if (referencedIds.isEmpty()) return emptyMap()

        val dir = projectDir(project.id)
        val result = LinkedHashMap<String, BinaryAsset>()
        val files = dir.listFiles().orEmpty()
        for (assetId in referencedIds) {
            val file = files.firstOrNull { it.nameWithoutExtension == assetId || it.name == assetId } ?: continue
            val bytes = file.readBytes()
            val mime = when (file.extension.lowercase()) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                else -> "image/jpeg"
            }
            val entry = IcfAssetEntry(
                id = assetId,
                fileName = file.name,
                mimeType = mime,
                sha256 = IdeonPackageCodec.sha256Hex(bytes),
                sizeBytes = bytes.size.toLong(),
            )
            result[assetId] = BinaryAsset(entry, bytes)
        }
        return result
    }

    fun resolveAssetFile(projectId: String, assetId: String): File? {
        val dir = File(rootDir, projectId)
        if (!dir.exists()) return null
        return dir.listFiles()?.firstOrNull {
            it.nameWithoutExtension == assetId || it.name == assetId
        }
    }

    fun deleteProjectAssets(projectId: String) {
        File(rootDir, projectId).deleteRecursively()
    }

    private fun downscaleAndCompress(rawBytes: ByteArray): Triple<ByteArray, Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return Triple(rawBytes, 0, 0)

        val maxSide = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxSide / sample > MAX_SIDE_PX * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            ?: return Triple(rawBytes, bounds.outWidth, bounds.outHeight)
        val curMax = max(decoded.width, decoded.height)
        val scaled = if (curMax > MAX_SIDE_PX) {
            val ratio = MAX_SIDE_PX.toFloat() / curMax.toFloat()
            val nw = max(1, (decoded.width * ratio).roundToInt())
            val nh = max(1, (decoded.height * ratio).roundToInt())
            Bitmap.createScaledBitmap(decoded, nw, nh, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val finalW = scaled.width
        val finalH = scaled.height
        val outBytes = ByteArrayOutputStream().use { baos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            scaled.recycle()
            baos.toByteArray()
        }
        return Triple(outBytes, finalW, finalH)
    }

    companion object {
        private const val MAX_SIDE_PX = 1600
    }
}
