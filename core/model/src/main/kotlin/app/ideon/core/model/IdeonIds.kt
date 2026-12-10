package app.ideon.core.model

import java.util.UUID

/**
 * Generates stable, collision-free identifiers for Ideon entities.
 * Permanent IDs keep semantic links and AI edits valid across renames.
 */
object IdeonIds {
    fun projectId(): String = newPrefixed("prj")
    fun nodeId(): String = newPrefixed("node")
    fun edgeId(): String = newPrefixed("edge")
    fun groupId(): String = newPrefixed("grp")
    fun blockId(): String = newPrefixed("blk")
    fun itemId(): String = newPrefixed("itm")
    fun sketchId(): String = newPrefixed("sk")

    private fun newPrefixed(prefix: String): String {
        val raw = UUID.randomUUID().toString().replace("-", "").take(12)
        return "${prefix}_$raw"
    }
}
