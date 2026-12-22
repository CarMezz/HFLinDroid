package io.hflindroid.app.engine

import android.content.Context
import io.hflindroid.app.BuildConfig
import io.hflindroid.app.data.AppSettings
import io.hflindroid.app.data.RuntimeMeta
import io.hflindroid.app.data.VmArch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

class QemuRuntime(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    val shareDir: File = File(context.filesDir, "hflindroid/qemu-share")
    private val markerFile = File(shareDir, ".extracted_version")
    val meta: RuntimeMeta by lazy { loadMeta() }

    private fun loadMeta(): RuntimeMeta = runCatching {
        context.assets.open("qemu-meta.json").bufferedReader().use {
            json.decodeFromString<RuntimeMeta>(it.readText())
        }
    }.getOrDefault(RuntimeMeta(variant = BuildConfig.QEMU_BUNDLE_MODE))

    fun nativeLibDir(): File = File(context.applicationInfo.nativeLibraryDir)

    fun resolveBinary(binaryKey: String, settings: AppSettings): File? {
        // 1. User-specified external binary directory
        if (settings.externalQemuBinaryDir.isNotBlank()) {
            val extDir = File(settings.externalQemuBinaryDir)
            val ext = File(extDir, binaryKey)
            if (ext.exists() && ext.canExecute()) return ext
        }
        // 2. Bundled binary inside nativeLibraryDir (libqemu_*.so)
        val mapped = meta.binaries[binaryKey] ?: when (binaryKey) {
            "qemu-system-x86_64" -> "libqemu_x86_64.so"
            "qemu-system-aarch64" -> "libqemu_aarch64.so"
            "qemu-img" -> "libqemu_img.so"
            else -> null
        }
        if (mapped != null) {
            val bundled = File(nativeLibDir(), mapped)
            if (bundled.exists()) return bundled
        }
        return null
    }

    fun resolveQemuForArch(arch: VmArch, settings: AppSettings): File? =
        resolveBinary(arch.binaryKey, settings)

    fun resolveQemuImg(settings: AppSettings): File? =
        resolveBinary("qemu-img", settings)

    fun resolveShareDir(settings: AppSettings): File {
        if (settings.externalFirmwareDir.isNotBlank()) {
            val ext = File(settings.externalFirmwareDir)
            if (ext.exists() && ext.isDirectory) return ext
        }
        return shareDir
    }

    fun hasBundledQemu(settings: AppSettings): Boolean =
        resolveBinary("qemu-system-x86_64", settings) != null

    fun hasAarch64(settings: AppSettings): Boolean =
        resolveBinary("qemu-system-aarch64", settings) != null

    fun isKvmAvailable(): Boolean {
        val kvm = File("/dev/kvm")
        return kvm.exists() && kvm.canRead() && kvm.canWrite()
    }

    fun uefiCodeFile(settings: AppSettings, arch: VmArch): File? {
        val base = resolveShareDir(settings)
        val candidates = if (arch == VmArch.AARCH64) {
            listOf("edk2-aarch64-code.fd", "firmware/QEMU_EFI.fd", "firmware/edk2-aarch64-code.fd")
        } else {
            buildList {
                if (meta.uefiCode.isNotBlank()) add(meta.uefiCode)
                addAll(
                    listOf(
                        "edk2-x86_64-code.fd",
                        "firmware/OVMF_CODE.fd",
                        "firmware/edk2-x86_64-code.fd",
                        "OVMF_CODE.fd"
                    )
                )
            }
        }
        return candidates.map { File(base, it) }.firstOrNull { it.exists() && it.length() > 0 }
    }

    fun uefiVarsTemplateFile(settings: AppSettings, arch: VmArch): File? {
        val base = resolveShareDir(settings)
        val candidates = if (arch == VmArch.AARCH64) {
            listOf("edk2-arm-vars.fd", "firmware/edk2-arm-vars.fd")
        } else {
            buildList {
                if (meta.uefiVars.isNotBlank()) add(meta.uefiVars)
                addAll(
                    listOf(
                        "edk2-i386-vars.fd",
                        "firmware/OVMF_VARS.fd",
                        "firmware/edk2-i386-vars.fd",
                        "OVMF_VARS.fd"
                    )
                )
            }
        }
        return candidates.map { File(base, it) }.firstOrNull { it.exists() && it.length() > 0 }
    }

    suspend fun ensureFirmwareExtracted(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val expectedStamp = "${BuildConfig.VERSION_NAME}-${meta.variant}-${meta.qemuVersion}-${meta.firmwareCount}"
            if (markerFile.exists() && markerFile.readText().trim() == expectedStamp) {
                return@runCatching
            }
            val list = runCatching { context.assets.list("qemu-share").orEmpty() }.getOrDefault(emptyArray())
            if (list.isEmpty()) return@runCatching
            shareDir.mkdirs()
            copyAssetDir("qemu-share", shareDir)
            markerFile.writeText(expectedStamp)
        }
    }

    private fun copyAssetDir(assetPath: String, destDir: File) {
        val entries = context.assets.list(assetPath).orEmpty()
        if (entries.isEmpty()) {
            // Leaf file
            destDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(destDir).use { output ->
                    input.copyTo(output)
                }
            }
        } else {
            destDir.mkdirs()
            for (name in entries) {
                copyAssetDir("$assetPath/$name", File(destDir, name))
            }
        }
    }

    suspend fun createQcow2Disk(
        targetFile: File,
        sizeGb: Int,
        settings: AppSettings
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val qemuImg = resolveQemuImg(settings)
                ?: error("qemu-img not available. Use a QEMU-bundled APK (x86_64-only / full) or configure external QEMU path.")
            targetFile.parentFile?.mkdirs()
            val cmd = listOf(
                qemuImg.absolutePath,
                "create",
                "-f",
                "qcow2",
                "-o",
                "preallocation=metadata,lazy_refcounts=on",
                targetFile.absolutePath,
                "${sizeGb.coerceIn(1, 512)}G"
            )
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["TMPDIR"] = File(context.filesDir, "hflindroid/tmp").apply { mkdirs() }.absolutePath
            pb.environment()["HOME"] = context.filesDir.absolutePath
            val proc = pb.start()
            val out = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            if (code != 0) error("qemu-img failed ($code): $out")
            out.ifBlank { "Created ${targetFile.name} (${sizeGb}G qcow2)" }
        }
    }

    suspend fun resizeDisk(
        targetFile: File,
        addGb: Int,
        settings: AppSettings
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val qemuImg = resolveQemuImg(settings)
                ?: error("qemu-img not available.")
            val cmd = listOf(qemuImg.absolutePath, "resize", targetFile.absolutePath, "+${addGb}G")
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText()
            val code = proc.waitFor()
            if (code != 0) error("qemu-img resize failed ($code): $out")
            out.ifBlank { "Resized ${targetFile.name} (+${addGb}G)" }
        }
    }
}
