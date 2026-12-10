package app.ideon.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.ideon.BuildConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdatePhase {
    data object Idle : UpdatePhase
    data object Checking : UpdatePhase
    data object UpToDate : UpdatePhase
    data class Available(val update: AvailableUpdate) : UpdatePhase
    data class Downloading(
        val update: AvailableUpdate,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdatePhase

    data class ReadyToInstall(
        val update: AvailableUpdate,
        val apkFile: File,
    ) : UpdatePhase

    data class Error(val message: String) : UpdatePhase
}

data class UpdateUiState(
    val sourceInput: String = "",
    val autoCheckEnabled: Boolean = true,
    val autoDownloadOnWifi: Boolean = true,
    val lastCheckedAtMs: Long = 0L,
    val dismissedTag: String? = null,
    val phase: UpdatePhase = UpdatePhase.Idle,
)

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    FILE_MISSING,
    ERROR,
}

class AppUpdater(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeCheckJob: Job? = null
    private var activeDownloadJob: Job? = null
    private var sessionAutoChecked = false
    private var pendingInstallFile: File? = null

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    init {
        scope.launch(ioDispatcher) {
            cleanupStaleDownloads()
        }
    }

    private fun loadInitialState(): UpdateUiState {
        val savedSource = if (prefs.contains(KEY_UPDATE_SOURCE)) {
            prefs.getString(KEY_UPDATE_SOURCE, "") ?: ""
        } else {
            BuildConfig.DEFAULT_UPDATE_REPO
        }
        return UpdateUiState(
            sourceInput = savedSource,
            autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true),
            autoDownloadOnWifi = prefs.getBoolean(KEY_AUTO_DOWNLOAD_WIFI, true),
            lastCheckedAtMs = prefs.getLong(KEY_LAST_CHECK_MS, 0L),
            dismissedTag = prefs.getString(KEY_DISMISSED_TAG, null),
            phase = UpdatePhase.Idle,
        )
    }

    fun updateSourceInput(rawInput: String) {
        val cleaned = rawInput.trim()
        prefs.edit().putString(KEY_UPDATE_SOURCE, cleaned).apply()
        _state.update { it.copy(sourceInput = cleaned) }
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        _state.update { it.copy(autoCheckEnabled = enabled) }
    }

    fun setAutoDownloadOnWifi(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_DOWNLOAD_WIFI, enabled).apply()
        _state.update { it.copy(autoDownloadOnWifi = enabled) }
    }

    fun dismissBannerForVersion(tagName: String) {
        prefs.edit().putString(KEY_DISMISSED_TAG, tagName).apply()
        _state.update { it.copy(dismissedTag = tagName) }
    }

    fun maybeAutoCheckOnLaunch() {
        val cur = _state.value
        if (!cur.autoCheckEnabled || sessionAutoChecked) return
        val now = System.currentTimeMillis()
        if (now - cur.lastCheckedAtMs < AUTO_CHECK_COOLDOWN_MS) return
        val source = UpdateVersionParser.parseUpdateSource(cur.sourceInput) ?: return
        sessionAutoChecked = true
        launchCheck(source = source, manual = false)
    }

    fun checkForUpdatesNow() {
        val cur = _state.value
        val source = UpdateVersionParser.parseUpdateSource(cur.sourceInput)
        if (source == null) {
            _state.update {
                it.copy(phase = UpdatePhase.Error("Укажите репозиторий GitHub (owner/repo) или HTTPS URL"))
            }
            return
        }
        prefs.edit().remove(KEY_DISMISSED_TAG).apply()
        _state.update { it.copy(dismissedTag = null) }
        launchCheck(source = source, manual = true)
    }

    fun downloadUpdate(update: AvailableUpdate) {
        if (activeDownloadJob?.isActive == true) return
        activeDownloadJob = scope.launch {
            downloadUpdateInternal(update)
        }
    }

    fun launchInstall(apkFile: File): InstallLaunchResult {
        if (!apkFile.exists() || apkFile.length() < MIN_APK_BYTES) {
            pendingInstallFile = null
            _state.update { it.copy(phase = UpdatePhase.Error("Файл обновления не найден")) }
            return InstallLaunchResult.FILE_MISSING
        }
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            pendingInstallFile = apkFile
            return InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            }
            appContext.startActivity(intent)
            pendingInstallFile = null
            InstallLaunchResult.LAUNCHED
        }.getOrElse { err ->
            _state.update {
                it.copy(phase = UpdatePhase.Error("Не удалось запустить установщик: ${err.message}"))
            }
            InstallLaunchResult.ERROR
        }
    }

    fun onUnknownSourcesSettingsReturned(): InstallLaunchResult? {
        val pending = pendingInstallFile ?: return null
        if (!appContext.packageManager.canRequestPackageInstalls()) {
            return InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
        }
        return launchInstall(pending)
    }

    fun buildUnknownSourcesSettingsIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${appContext.packageName}"),
    )

    private fun launchCheck(source: UpdateSource, manual: Boolean) {
        if (activeCheckJob?.isActive == true) return
        activeCheckJob = scope.launch {
            if (manual || _state.value.phase is UpdatePhase.Idle || _state.value.phase is UpdatePhase.Error) {
                _state.update { it.copy(phase = UpdatePhase.Checking) }
            }
            val result = withContext(ioDispatcher) {
                fetchAndParseUpdate(source)
            }
            val now = System.currentTimeMillis()
            prefs.edit().putLong(KEY_LAST_CHECK_MS, now).apply()

            result.onSuccess { available ->
                if (available == null) {
                    _state.update {
                        it.copy(
                            lastCheckedAtMs = now,
                            phase = if (manual) UpdatePhase.UpToDate else UpdatePhase.Idle,
                        )
                    }
                    return@onSuccess
                }

                val existingApk = withContext(ioDispatcher) {
                    findValidCachedApk(available)
                }
                if (existingApk != null) {
                    _state.update {
                        it.copy(
                            lastCheckedAtMs = now,
                            phase = UpdatePhase.ReadyToInstall(available, existingApk),
                        )
                    }
                    return@onSuccess
                }

                var shouldAutoDownload = false
                _state.update { cur ->
                    shouldAutoDownload = !manual &&
                        cur.autoDownloadOnWifi &&
                        cur.dismissedTag != available.tagName &&
                        isOnUnmeteredWifi()
                    cur.copy(
                        lastCheckedAtMs = now,
                        phase = UpdatePhase.Available(available),
                    )
                }

                if (shouldAutoDownload) {
                    downloadUpdate(available)
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        lastCheckedAtMs = now,
                        phase = if (manual) {
                            UpdatePhase.Error(err.message ?: "Ошибка проверки обновления")
                        } else {
                            UpdatePhase.Idle
                        },
                    )
                }
            }
        }
    }

    private fun fetchAndParseUpdate(source: UpdateSource): Result<AvailableUpdate?> = runCatching {
        val body = httpGetString(source.apiUrl)
        val isDebug = BuildConfig.VERSION_NAME.contains("debug", ignoreCase = true)
        UpdateVersionParser.parseResponseIfNewer(
            source = source,
            responseJson = body,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
            isCurrentDebugBuild = isDebug,
        )
    }

    private suspend fun downloadUpdateInternal(update: AvailableUpdate) {
        val targetFile = targetApkFile(update)
        val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
        _state.update {
            it.copy(phase = UpdatePhase.Downloading(update, downloadedBytes = 0L, totalBytes = update.sizeBytes))
        }

        val result = withContext(ioDispatcher) {
            runCatching {
                val updatesDir = targetFile.parentFile
                if (updatesDir != null && !updatesDir.exists()) {
                    updatesDir.mkdirs()
                }
                if (partFile.exists()) partFile.delete()

                val conn = openHttpsWithRedirects(update.apkUrl)
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IOException("HTTP $code при загрузке APK")
                    }
                    val reportedLen = conn.contentLengthLong.takeIf { it > 0L } ?: update.sizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    var downloaded = 0L
                    var lastProgressEmitMs = 0L

                    conn.inputStream.use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastProgressEmitMs >= 100L) {
                                    lastProgressEmitMs = now
                                    _state.update {
                                        it.copy(phase = UpdatePhase.Downloading(update, downloaded, reportedLen))
                                    }
                                }
                            }
                            output.flush()
                        }
                    }

                    if (reportedLen > 0L && downloaded != reportedLen) {
                        throw IOException("Загрузка прервалась ($downloaded / $reportedLen байт)")
                    }

                    val expectedSha = update.sha256
                    if (expectedSha != null) {
                        val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                            throw IOException("Контрольная сумма APK не совпала")
                        }
                    }

                    validateApkFile(partFile)?.let { reason ->
                        throw IOException(reason)
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!partFile.renameTo(targetFile)) {
                        partFile.copyTo(targetFile, overwrite = true)
                        partFile.delete()
                    }
                    targetFile
                } finally {
                    conn.disconnect()
                }
            }
        }

        result.onSuccess { readyFile ->
            _state.update { it.copy(phase = UpdatePhase.ReadyToInstall(update, readyFile)) }
        }.onFailure { err ->
            withContext(ioDispatcher) {
                if (partFile.exists()) partFile.delete()
            }
            _state.update {
                it.copy(phase = UpdatePhase.Error(err.message ?: "Ошибка скачивания обновления"))
            }
        }
    }

    private fun httpGetString(rawUrl: String): String {
        val conn = openHttpsWithRedirects(rawUrl)
        try {
            val code = conn.responseCode
            if (code == 403) throw IOException("Лимит GitHub API исчерпан, повторите позже")
            if (code == 404) throw IOException("Релиз или репозиторий не найден")
            if (code !in 200..299) throw IOException("Ошибка сети: HTTP $code")

            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(4096)
                var total = 0
                while (true) {
                    val n = reader.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_MANIFEST_CHARS) {
                        throw IOException("Ответ сервера слишком велик")
                    }
                    sb.append(buf, 0, n)
                }
                return sb.toString()
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openHttpsWithRedirects(rawUrl: String): HttpURLConnection {
        var currentUrl = rawUrl
        repeat(6) {
            if (!currentUrl.startsWith("https://", ignoreCase = true)) {
                throw IOException("Разрешены только HTTPS-ссылки")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "Ideon-Android/${BuildConfig.VERSION_NAME}")
                setRequestProperty("Accept", "application/vnd.github+json, application/json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            }
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Пустой редирект при загрузке")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Слишком много редиректов")
    }

    private fun findValidCachedApk(update: AvailableUpdate): File? {
        val file = targetApkFile(update)
        if (!file.exists() || file.length() < MIN_APK_BYTES) return null
        if (update.sizeBytes > 0L && file.length() != update.sizeBytes) {
            file.delete()
            return null
        }
        val err = validateApkFile(file)
        if (err != null) {
            file.delete()
            return null
        }
        return file
    }

    private fun validateApkFile(apkFile: File): String? {
        if (!apkFile.exists() || apkFile.length() < MIN_APK_BYTES) {
            return "APK повреждён или неполный"
        }
        val header = ByteArray(2)
        apkFile.inputStream().use {
            if (it.read(header) < 2) return "Неверный формат APK"
        }
        if (header[0] != 0x50.toByte() || header[1] != 0x4B.toByte()) {
            return "Скачанный файл не является APK"
        }

        val archiveInfo = getArchivePackageInfo(apkFile)
            ?: return "Не удалось прочитать пакет APK"
        if (archiveInfo.packageName != appContext.packageName) {
            return "Несовпадающий packageName (${archiveInfo.packageName})"
        }

        val archiveSigs = extractSigningDigests(archiveInfo)
        val installedInfo = getInstalledPackageInfo()
        val installedSigs = installedInfo?.let(::extractSigningDigests).orEmpty()
        if (archiveSigs.isNotEmpty() && installedSigs.isNotEmpty() && archiveSigs.intersect(installedSigs).isEmpty()) {
            return "Подпись нового APK отличается от установленной версии"
        }
        return null
    }

    private fun cleanupStaleDownloads() {
        val dir = File(appContext.cacheDir, "updates")
        if (!dir.exists()) return
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part")) {
                file.delete()
                return@forEach
            }
            if (file.name.endsWith(".apk")) {
                val info = getArchivePackageInfo(file)
                if (info == null) {
                    file.delete()
                } else {
                    val apkCode = packageVersionCode(info)
                    if (apkCode <= BuildConfig.VERSION_CODE) {
                        file.delete()
                    }
                }
            }
        }
    }

    private fun targetApkFile(update: AvailableUpdate): File {
        val safeTag = update.tagName.replace(Regex("[^a-zA-Z0-9._-]+"), "_")
        return File(File(appContext.cacheDir, "updates"), "ideon-$safeTag.apk")
    }

    private fun isOnUnmeteredWifi(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(apkFile: File): PackageInfo? {
        val pm = appContext.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(): PackageInfo? {
        val pm = appContext.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(appContext.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(appContext.packageName, flags)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractSigningDigests(info: PackageInfo): Set<String> {
        val md = MessageDigest.getInstance("SHA-256")
        val out = HashSet<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            val sigs = if (signingInfo != null) {
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners
                else signingInfo.signingCertificateHistory
            } else {
                null
            }
            sigs?.forEach { sig ->
                val hex = md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
                out += hex
            }
        } else {
            info.signatures?.forEach { sig ->
                val hex = md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
                out += hex
            }
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun packageVersionCode(info: PackageInfo): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            info.versionCode
        }
    }

    private companion object {
        const val PREFS_NAME = "ideon_prefs"
        const val KEY_UPDATE_SOURCE = "update_source"
        const val KEY_AUTO_CHECK = "update_auto_check"
        const val KEY_AUTO_DOWNLOAD_WIFI = "update_auto_download_wifi"
        const val KEY_LAST_CHECK_MS = "update_last_check_ms"
        const val KEY_DISMISSED_TAG = "update_dismissed_tag"
        const val AUTO_CHECK_COOLDOWN_MS = 60_000L
        const val MIN_APK_BYTES = 100_000L
        const val MAX_MANIFEST_CHARS = 512 * 1024
    }
}
