package io.hflindroid.app.engine

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import java.io.File

data class HostHardwareProfile(
    val totalCores: Int,
    val bigCoreIndices: List<Int>,
    val bigCoreMaskHex: String,
    val totalRamMb: Int,
    val safeVmRamMb: Int,
    val recommendedCores: Int,
    val recommendedTbSizeMb: Int,
    val tasksetPath: String?
)

class PerformanceTuner(private val context: Context) {
    private var wakeLock: PowerManager.WakeLock? = null
    private var hintSession: Any? = null

    fun detectHardware(): HostHardwareProfile {
        val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val freqs = (0 until totalCores).map { idx ->
            val f = File("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
            val khz = runCatching { if (f.exists()) f.readText().trim().toLong() else 0L }.getOrDefault(0L)
            idx to khz
        }
        val maxKhz = freqs.maxOfOrNull { it.second } ?: 0L
        val minKhz = freqs.filter { it.second > 0L }.minOfOrNull { it.second } ?: 0L
        // Only treat cores as separate "big" cluster when clock gap is meaningful (>= 20%)
        val bigCores = if (maxKhz > 0L && minKhz > 0L && maxKhz >= (minKhz * 1.20).toLong()) {
            val threshold = (maxKhz * 0.78).toLong()
            val selected = freqs.filter { it.second >= threshold }.map { it.first }
            if (selected.isNotEmpty()) selected else (0 until totalCores).toList()
        } else {
            // Near-symmetric clocks (e.g. 2x2.2GHz + 6x2.0GHz): let all cores work together
            (0 until totalCores).toList()
        }

        var mask = 0L
        bigCores.forEach { idx ->
            if (idx in 0..62) mask = mask or (1L shl idx)
        }
        val maskHex = if (mask != 0L) mask.toString(16) else ""

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val totalRamMb = (mi.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1024)
        // Leave >= 2048 MB headroom on >= 6 GB devices so LMKD doesn't kill the VM
        val headroom = when {
            totalRamMb >= 10000 -> 3072
            totalRamMb >= 6000 -> 2048
            else -> 1280
        }
        val safeVmRamMb = ((totalRamMb - headroom).coerceAtLeast(512) / 256) * 256
        // Never cap recommended cores below 4 on 8-core phones with near-symmetric clocks
        val recCores = if (bigCores.size >= 4) bigCores.size.coerceIn(4, 6) else (totalCores / 2).coerceIn(2, 4)
        val recTbSizeMb = when {
            totalRamMb >= 8000 -> 512
            totalRamMb >= 4000 -> 256
            else -> 128
        }

        val taskset = listOf(
            "/system/bin/taskset",
            "/system/xbin/taskset",
            "/usr/bin/taskset"
        ).firstOrNull { File(it).let { f -> f.exists() && f.canExecute() } }

        return HostHardwareProfile(
            totalCores = totalCores,
            bigCoreIndices = bigCores,
            bigCoreMaskHex = maskHex,
            totalRamMb = totalRamMb,
            safeVmRamMb = safeVmRamMb,
            recommendedCores = recCores,
            recommendedTbSizeMb = recTbSizeMb,
            tasksetPath = taskset
        )
    }

    fun wrapCommandWithTaskset(cmd: List<String>, enabled: Boolean, requestedCores: Int = 4): Pair<List<String>, String?> {
        if (!enabled) return cmd to null
        val hw = detectHardware()
        val bin = hw.tasksetPath ?: return cmd to null
        // Never pin a multi-core VM onto fewer CPU cores than it needs (prevents choking 2+6 SoCs)
        if (hw.bigCoreIndices.isEmpty() ||
            hw.bigCoreIndices.size < requestedCores ||
            hw.bigCoreIndices.size >= hw.totalCores ||
            hw.bigCoreMaskHex.isBlank()
        ) {
            return cmd to null
        }
        return (listOf(bin, hw.bigCoreMaskHex) + cmd) to "0x${hw.bigCoreMaskHex} (cores ${hw.bigCoreIndices.joinToString(",")})"
    }

    fun availableRamMb(): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        return (mi.availMem / (1024L * 1024L)).toInt().coerceAtLeast(256)
    }

    fun acquireWakeLock() {
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (wakeLock?.isHeld == true) return
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HFLinDroid:VmBoost").apply {
                setReferenceCounted(false)
                acquire(6L * 60 * 60 * 1000) // 6h safety cap
            }
        }
    }

    fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    fun applySessionWindowBoost(activity: Activity?, enabled: Boolean) {
        if (activity == null) return
        runCatching {
            activity.window.setSustainedPerformanceMode(enabled)
        }
        if (enabled) {
            runCatching {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    val mgr = context.getSystemService(Context.PERFORMANCE_HINT_SERVICE) as? PerformanceHintManager
                    if (mgr != null && hintSession == null) {
                        val tids = intArrayOf(Process.myTid())
                        hintSession = mgr.createHintSession(tids, 16_666_666L) // 60Hz target
                    }
                }
            }
        } else {
            releaseHintSession()
        }
    }

    fun releaseHintSession() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                (hintSession as? PerformanceHintManager.Session)?.close()
            }
        }
        hintSession = null
    }

    fun openBatteryOptimizationSettings(context: Context) {
        runCatching {
            val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }
}
