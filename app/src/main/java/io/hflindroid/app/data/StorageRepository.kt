package io.hflindroid.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class StorageRepository(private val context: Context) {
    val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Private app dir: configs, temp files, per-VM runtime data (UEFI vars). Never shown to the user. */
    private val configDir: File = File(context.filesDir, "hflindroid").apply { mkdirs() }
    val rootDir: File get() = configDir
    val tmpDir: File = File(configDir, "tmp").apply { mkdirs() }

    private val vmsFile = File(configDir, "vms.json")
    private val profilesFile = File(configDir, "input_profiles.json")
    private val settingsFile = File(configDir, "settings.json")

    private val _vms = MutableStateFlow<List<VmConfig>>(emptyList())
    val vms: StateFlow<List<VmConfig>> = _vms.asStateFlow()

    private val _profiles = MutableStateFlow<List<InputProfile>>(emptyList())
    val profiles: StateFlow<List<InputProfile>> = _profiles.asStateFlow()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _allFilesAccess = MutableStateFlow(false)
    val allFilesAccess: StateFlow<Boolean> = _allFilesAccess.asStateFlow()

    // ---- User-visible storage (ISO / disks / shared folder) ----

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    fun refreshStorageState() {
        _allFilesAccess.value = hasAllFilesAccess()
    }

    /**
     * Where ISOs and virtual disks live. Priority:
     * 1. custom folder from Settings
     * 2. /storage/emulated/0/HFLinDroid (needs "All files access")
     * 3. Android/data/<pkg>/files/HFLinDroid
     * 4. private app dir (last resort)
     */
    val dataRoot: File
        get() {
            val custom = _settings.value.customStorageDir.trim()
            if (custom.isNotEmpty()) {
                val f = File(custom)
                if ((f.isDirectory || f.mkdirs()) && f.canWrite()) return f
            }
            if (hasAllFilesAccess()) {
                val f = File(Environment.getExternalStorageDirectory(), "HFLinDroid")
                if ((f.isDirectory || f.mkdirs()) && f.canWrite()) return f
            }
            context.getExternalFilesDir(null)?.let {
                val f = File(it, "HFLinDroid")
                if (f.isDirectory || f.mkdirs()) return f
            }
            return File(configDir, "data").apply { mkdirs() }
        }

    val isoDir: File get() = File(dataRoot, "ISO").apply { mkdirs() }
    val diskDir: File get() = File(dataRoot, "Disks").apply { mkdirs() }
    val sharedDir: File get() = File(dataRoot, "Shared").apply { mkdirs() }

    init {
        loadAll()
        refreshStorageState()
    }

    private fun loadAll() {
        _settings.value = runCatching {
            if (settingsFile.exists()) {
                json.decodeFromString<AppSettings>(settingsFile.readText())
            } else {
                AppSettings()
            }
        }.getOrDefault(AppSettings())

        _vms.value = runCatching {
            if (vmsFile.exists()) {
                json.decodeFromString<List<VmConfig>>(vmsFile.readText())
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())

        val userProfiles = runCatching {
            if (profilesFile.exists()) {
                json.decodeFromString<List<InputProfile>>(profilesFile.readText())
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())
        _profiles.value = Presets.builtInInputProfiles + userProfiles.filter { !it.builtIn }
    }

    fun saveSettings(updated: AppSettings) {
        _settings.value = updated
        runCatching { settingsFile.writeText(json.encodeToString(updated)) }
    }

    fun upsertVm(vm: VmConfig) {
        val current = _vms.value.toMutableList()
        val idx = current.indexOfFirst { it.id == vm.id }
        if (idx >= 0) current[idx] = vm else current.add(0, vm)
        _vms.value = current
        persistVms()
    }

    fun deleteVm(vmId: String) {
        _vms.value = _vms.value.filterNot { it.id == vmId }
        persistVms()
    }

    /** Removes the OS from the library together with its virtual disk and library ISO. */
    fun deleteVmWithFiles(vm: VmConfig) {
        deleteVm(vm.id)
        if (vm.diskPath.isNotBlank()) deleteFile(vm.diskPath)
        if (vm.isoPath.isNotBlank()) {
            val parent = File(vm.isoPath).parentFile
            if (parent != null && parent.canonicalPath == isoDir.canonicalPath) deleteFile(vm.isoPath)
        }
        File(configDir, "vm_${vm.id}").deleteRecursively()
    }

    fun duplicateVm(vm: VmConfig): VmConfig {
        val copy = vm.copy(
            id = UUID.randomUUID().toString(),
            name = "${vm.name} (Copy)",
            diskPath = "",
            vncDisplayPort = (vm.vncDisplayPort + 1).coerceAtMost(5999),
            qmpPort = (vm.qmpPort + 1).coerceAtMost(4999)
        )
        upsertVm(copy)
        return copy
    }

    /** Creates a library entry for an ISO file (disk is created lazily on first boot). */
    fun addIsoToLibrary(isoPath: String): VmConfig {
        val name = File(isoPath).nameWithoutExtension
        val tpl = Presets.detectTemplate(name)
        val vm = tpl.configBuilder().copy(
            name = name.take(28),
            isoPath = isoPath,
            allocatedDiskGb = tpl.recommendedDiskGb.coerceAtLeast(16)
        )
        upsertVm(vm)
        return vm
    }

    /** Picks up .iso files that the user dropped manually into the ISO folder. */
    fun syncLibraryWithIsoFolder(): Int {
        val known = _vms.value.map { it.isoPath }.filter { it.isNotBlank() }.toSet()
        var added = 0
        isoDir.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".iso", ignoreCase = true) && it.length() > 1_000_000L }
            .filter { it.absolutePath !in known }
            .forEach {
                addIsoToLibrary(it.absolutePath)
                added++
            }
        return added
    }

    private fun persistVms() {
        runCatching { vmsFile.writeText(json.encodeToString(_vms.value)) }
    }

    fun getProfile(id: String): InputProfile {
        return _profiles.value.firstOrNull { it.id == id } ?: Presets.builtInInputProfiles.first()
    }

    fun saveProfile(profile: InputProfile): InputProfile {
        val toSave = if (profile.builtIn) {
            profile.copy(
                id = UUID.randomUUID().toString(),
                name = "${profile.name} (Custom)",
                builtIn = false
            )
        } else {
            profile
        }
        val custom = _profiles.value.filter { !it.builtIn }.toMutableList()
        val idx = custom.indexOfFirst { it.id == toSave.id }
        if (idx >= 0) custom[idx] = toSave else custom.add(0, toSave)
        _profiles.value = Presets.builtInInputProfiles + custom
        persistCustomProfiles(custom)
        return toSave
    }

    fun deleteProfile(profileId: String) {
        val custom = _profiles.value.filter { !it.builtIn && it.id != profileId }
        _profiles.value = Presets.builtInInputProfiles + custom
        persistCustomProfiles(custom)
    }

    private fun persistCustomProfiles(custom: List<InputProfile>) {
        runCatching { profilesFile.writeText(json.encodeToString(custom)) }
    }

    fun exportProfileJson(profile: InputProfile): String = json.encodeToString(profile)

    fun importProfileJson(raw: String): Result<InputProfile> = runCatching {
        val parsed = json.decodeFromString<InputProfile>(raw)
        saveProfile(
            parsed.copy(
                id = UUID.randomUUID().toString(),
                builtIn = false
            )
        )
    }

    fun exportVmJson(vm: VmConfig): String = json.encodeToString(vm)

    fun importVmJson(raw: String): Result<VmConfig> = runCatching {
        val parsed = json.decodeFromString<VmConfig>(raw)
        val imported = parsed.copy(id = UUID.randomUUID().toString())
        upsertVm(imported)
        imported
    }

    fun listStorageFiles(): List<VirtualDiskInfo> {
        val isos = isoDir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.endsWith(".part") }
            .map { VirtualDiskInfo(it.absolutePath, it.name, it.length(), true) }
        val disks = diskDir.listFiles().orEmpty()
            .filter { it.isFile }
            .map { VirtualDiskInfo(it.absolutePath, it.name, it.length(), false) }
        return (isos + disks).sortedByDescending { it.isIso }
    }

    fun totalUsedBytes(): Long {
        fun dirSize(f: File): Long = if (!f.exists()) 0L else if (f.isFile) f.length() else f.listFiles().orEmpty().sumOf { dirSize(it) }
        return dirSize(dataRoot)
    }

    fun clearTmpCache() {
        tmpDir.listFiles().orEmpty().forEach { it.deleteRecursively() }
    }

    fun deleteFile(path: String): Boolean {
        val target = File(path)
        if (!target.exists()) return false
        val canon = target.canonicalPath
        val allowed = listOf(configDir, dataRoot).map { it.canonicalPath }
        return if (allowed.any { canon.startsWith(it) }) target.delete() else false
    }

    fun resolveDisplayName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "image_${System.currentTimeMillis()}.iso"
    }

    suspend fun importUriToStorage(
        uri: Uri,
        isIso: Boolean,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        var partFile: File? = null
        runCatching {
            val rawName = resolveDisplayName(uri).replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
            val destDir = if (isIso) isoDir else diskDir
            var dest = File(destDir, rawName)
            if (dest.exists()) {
                val stem = rawName.substringBeforeLast('.', rawName)
                val ext = if (rawName.contains('.')) ".${rawName.substringAfterLast('.')}" else ""
                dest = File(destDir, "${stem}_${System.currentTimeMillis() % 10000}$ext")
            }
            // Copy to a temp name first so a half-copied image is never picked up or booted.
            val part = File(destDir, dest.name + ".part")
            partFile = part

            var totalBytes = -1L
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst() && !c.isNull(0)) totalBytes = c.getLong(0)
                }
            }

            var copied = 0L
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(part).use { output ->
                    val buf = ByteArray(1024 * 1024)
                    var lastReport = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buf, 0, read)
                        copied += read
                        if (copied - lastReport >= 4L * 1024 * 1024) {
                            onProgress(copied, totalBytes)
                            lastReport = copied
                        }
                    }
                    output.fd.sync()
                    onProgress(copied, totalBytes.coerceAtLeast(copied))
                }
            } ?: error("Cannot open selected file")

            if (copied == 0L) error("The selected file is empty (0 bytes). If it is a cloud file, download it to the phone first.")
            if (totalBytes > 0 && copied != totalBytes) {
                error("Copy incomplete: $copied of $totalBytes bytes. Not enough free space?")
            }
            if (!part.renameTo(dest)) error("Cannot finalize ${dest.name}")
            partFile = null
            dest.absolutePath
        }.onFailure {
            runCatching { partFile?.delete() }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }
}
