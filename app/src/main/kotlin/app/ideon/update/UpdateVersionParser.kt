package app.ideon.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url")
    val downloadUrl: String = "",
    val digest: String? = null,
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
data class CustomUpdateManifestDto(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = "",
    val changelog: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String? = null,
)

data class AvailableUpdate(
    val tagName: String,
    val versionName: String,
    val versionCode: Int?,
    val changelog: String,
    val apkUrl: String,
    val assetName: String,
    val sizeBytes: Long,
    val sha256: String?,
)

sealed interface UpdateSource {
    val apiUrl: String
    val displayValue: String

    data class GitHubRepo(
        val owner: String,
        val repo: String,
    ) : UpdateSource {
        override val apiUrl: String = "https://api.github.com/repos/$owner/$repo/releases/latest"
        override val displayValue: String = "$owner/$repo"
    }

    data class DirectManifestUrl(
        override val apiUrl: String,
    ) : UpdateSource {
        override val displayValue: String = apiUrl
    }
}

data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val build: Int? = null,
) : Comparable<SemanticVersion> {
    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (build != null && other.build != null) return build.compareTo(other.build)
        return 0
    }

    companion object {
        private val CORE_REGEX = Regex("""(\d+)(?:\.(\d+))?(?:\.(\d+))?""")
        private val DIGITS_REGEX = Regex("""\d+""")

        fun parse(raw: String): SemanticVersion? {
            val cleaned = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .removePrefix("r")
                .removePrefix("R")
            if (cleaned.isEmpty()) return null

            val plusParts = cleaned.split('+', limit = 2)
            val corePart = plusParts[0].substringBefore('-')
            val match = CORE_REGEX.find(corePart) ?: return null

            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            val patch = match.groupValues[3].toIntOrNull() ?: 0
            val build = plusParts.getOrNull(1)?.let { b ->
                DIGITS_REGEX.find(b)?.value?.toIntOrNull()
            }
            return SemanticVersion(major = major, minor = minor, patch = patch, build = build)
        }
    }
}

object UpdateVersionParser {

    val LenientJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val OWNER_REPO_REGEX = Regex("""^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$""")
    private val GITHUB_URL_REGEX = Regex(
        """^https?://(?:www\.)?github\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:/.*)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val VERSION_CODE_COMMENT_REGEX = Regex("""<!--\s*ideon-version-code\s*:\s*(\d+)\s*-->""")

    fun parseUpdateSource(rawInput: String): UpdateSource? {
        val trimmed = rawInput.trim().trimEnd('/').removeSuffix(".git")
        if (trimmed.isEmpty()) return null

        OWNER_REPO_REGEX.matchEntire(trimmed)?.let { m ->
            return UpdateSource.GitHubRepo(owner = m.groupValues[1], repo = m.groupValues[2])
        }

        GITHUB_URL_REGEX.matchEntire(trimmed)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2].removeSuffix(".git")
            return UpdateSource.GitHubRepo(owner = owner, repo = repo)
        }

        if (trimmed.startsWith("https://", ignoreCase = true)) {
            return UpdateSource.DirectManifestUrl(apiUrl = trimmed)
        }
        return null
    }

    fun isNewerVersion(
        remoteVersionName: String,
        remoteVersionCode: Int?,
        currentVersionName: String,
        currentVersionCode: Int,
    ): Boolean {
        if (remoteVersionCode != null && remoteVersionCode > 0) {
            return remoteVersionCode > currentVersionCode
        }
        val remoteSem = SemanticVersion.parse(remoteVersionName)
        val currentSem = SemanticVersion.parse(currentVersionName)
        if (remoteSem != null && currentSem != null) {
            val baseCmp = compareValuesBy(remoteSem, currentSem, { it.major }, { it.minor }, { it.patch })
            if (baseCmp != 0) return baseCmp > 0
            val remoteBuild = remoteSem.build
            if (remoteBuild != null) {
                return remoteBuild > currentVersionCode
            }
            return false
        }
        return false
    }

    fun parseResponseIfNewer(
        source: UpdateSource,
        responseJson: String,
        currentVersionName: String,
        currentVersionCode: Int,
        isCurrentDebugBuild: Boolean = false,
    ): AvailableUpdate? {
        return when (source) {
            is UpdateSource.GitHubRepo -> {
                val dto = LenientJson.decodeFromString<GitHubReleaseDto>(responseJson)
                if (dto.draft) return null
                val rawTag = dto.tagName.ifBlank { dto.name }.trim()
                if (rawTag.isEmpty()) return null

                val embeddedCode = VERSION_CODE_COMMENT_REGEX.find(dto.body)
                    ?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: SemanticVersion.parse(rawTag)?.build

                val cleanVersionName = rawTag.removePrefix("v").removePrefix("V").substringBefore('+')
                if (!isNewerVersion(rawTag, embeddedCode, currentVersionName, currentVersionCode)) {
                    return null
                }

                val apkAsset = selectApkAsset(dto.assets, isCurrentDebugBuild) ?: return null
                if (!apkAsset.downloadUrl.startsWith("https://", ignoreCase = true)) return null

                val cleanChangelog = dto.body
                    .replace(VERSION_CODE_COMMENT_REGEX, "")
                    .trim()

                val sha256 = apkAsset.digest
                    ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.length == 64 }

                AvailableUpdate(
                    tagName = rawTag,
                    versionName = cleanVersionName,
                    versionCode = embeddedCode,
                    changelog = cleanChangelog,
                    apkUrl = apkAsset.downloadUrl,
                    assetName = apkAsset.name,
                    sizeBytes = apkAsset.size,
                    sha256 = sha256,
                )
            }
            is UpdateSource.DirectManifestUrl -> {
                val dto = LenientJson.decodeFromString<CustomUpdateManifestDto>(responseJson)
                if (!dto.apkUrl.startsWith("https://", ignoreCase = true)) return null
                val codeOrNull = dto.versionCode.takeIf { it > 0 }
                if (!isNewerVersion(dto.versionName, codeOrNull, currentVersionName, currentVersionCode)) {
                    return null
                }
                AvailableUpdate(
                    tagName = "v${dto.versionName.removePrefix("v")}",
                    versionName = dto.versionName.removePrefix("v"),
                    versionCode = codeOrNull,
                    changelog = dto.changelog.trim(),
                    apkUrl = dto.apkUrl,
                    assetName = dto.apkUrl.substringAfterLast('/').ifBlank { "ideon-update.apk" },
                    sizeBytes = dto.sizeBytes,
                    sha256 = dto.sha256?.trim()?.lowercase()?.takeIf { it.length == 64 },
                )
            }
        }
    }

    private fun selectApkAsset(
        assets: List<GitHubAssetDto>,
        isCurrentDebugBuild: Boolean,
    ): GitHubAssetDto? {
        val apkAssets = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        if (apkAssets.isEmpty()) return null
        return if (isCurrentDebugBuild) {
            apkAssets.firstOrNull { it.name.contains("debug", ignoreCase = true) }
                ?: apkAssets.first()
        } else {
            apkAssets.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
                ?: apkAssets.first()
        }
    }
}
