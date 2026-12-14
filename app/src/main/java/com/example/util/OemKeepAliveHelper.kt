package com.example.util

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

data class OemKeepAliveGuide(
    val brandTitle: String,
    val isBatteryUnrestricted: Boolean,
    val steps: List<String>,
    val callRecordingPathHint: String
)

object OemKeepAliveHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isDeviceCharging(context: Context): Boolean {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    fun getOemGuide(context: Context, isChinese: Boolean = false): OemKeepAliveGuide {
        val manufacturer = Build.MANUFACTURER.lowercase(Locale.US)
        val unrestricted = isIgnoringBatteryOptimizations(context)

        return when {
            manufacturer.contains("samsung") -> {
                OemKeepAliveGuide(
                    brandTitle = if (isChinese) "三星 Galaxy (One UI)" else "Samsung Galaxy (One UI)",
                    isBatteryUnrestricted = unrestricted,
                    steps = if (isChinese) listOf(
                        "应用信息 → 电池 → 选择「不受限制」，防止 One UI 休眠 Daytrace",
                        "设备维护 → 电池 → 后台使用限制 → 将 Daytrace 加入「从不自动休眠的应用」",
                        "在三星电话 App → 设置 → 录制通话 → 开启自动录音，再在本页绑定 Recordings/Call"
                    ) else listOf(
                        "App Info → Battery → select \"Unrestricted\" so One UI won't put Daytrace to sleep",
                        "Device Care → Battery → Background usage limits → add Daytrace to \"Never auto sleeping apps\"",
                        "In Samsung Phone app → Settings → Record calls → enable Auto record, then link Recordings/Call here"
                    ),
                    callRecordingPathHint = "Internal storage / Recordings / Call"
                )
            }
            manufacturer.contains("google") -> {
                OemKeepAliveGuide(
                    brandTitle = if (isChinese) "Google Pixel (原生 Android)" else "Google Pixel (Android)",
                    isBatteryUnrestricted = unrestricted,
                    steps = if (isChinese) listOf(
                        "应用信息 → 应用电池用量 → 允许后台使用并选择「不受限制」",
                        "保持通知栏的 Daytrace 采集常驻通知可见，确保全天不中断"
                    ) else listOf(
                        "App Info → App battery usage → allow background usage & choose \"Unrestricted\"",
                        "Keep the Daytrace capture notification visible for uninterrupted all-day sessions"
                    ),
                    callRecordingPathHint = "Recordings / Call"
                )
            }
            manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco") -> {
                OemKeepAliveGuide(
                    brandTitle = if (isChinese) "小米 / Redmi (HyperOS / MIUI)" else "Xiaomi / Redmi (HyperOS)",
                    isBatteryUnrestricted = unrestricted,
                    steps = if (isChinese) listOf(
                        "应用信息 → 省电策略 → 选择「无限制」",
                        "在应用权限中开启「自启动」",
                        "在最近任务界面长按 Daytrace 并点击「锁定」小锁图标"
                    ) else listOf(
                        "App Info → Battery saver → set to \"No restrictions\"",
                        "Enable \"Autostart\" in App Info permissions",
                        "In Recents view, long-press Daytrace and tap the lock icon"
                    ),
                    callRecordingPathHint = "MIUI/sound_recorder/call_rec or Recordings/Call"
                )
            }
            manufacturer.contains("oneplus") || manufacturer.contains("oppo") || manufacturer.contains("realme") -> {
                OemKeepAliveGuide(
                    brandTitle = if (isChinese) "一加 / OPPO (ColorOS / OxygenOS)" else "OnePlus / OPPO (OxygenOS / ColorOS)",
                    isBatteryUnrestricted = unrestricted,
                    steps = if (isChinese) listOf(
                        "应用信息 → 耗电管理 → 开启「允许后台活动」与「允许自启动」",
                        "在最近任务中将 Daytrace 上锁保活"
                    ) else listOf(
                        "App Info → Battery usage → enable \"Allow background activity\" & \"Allow auto launch\"",
                        "Lock Daytrace in the Recents switcher"
                    ),
                    callRecordingPathHint = "Music/Recordings/Call Recordings"
                )
            }
            else -> {
                OemKeepAliveGuide(
                    brandTitle = "${Build.MANUFACTURER} (${Build.MODEL})",
                    isBatteryUnrestricted = unrestricted,
                    steps = if (isChinese) listOf(
                        "将 Daytrace 的电池策略设为「无限制」",
                        "保持前台服务通知常驻，避免系统回收录音进程",
                        "在系统拨号器中开启自动通话录音，并通过 SAF 绑定录音文件夹"
                    ) else listOf(
                        "Set Daytrace battery usage to \"Unrestricted\"",
                        "Keep foreground capture notification enabled",
                        "Enable your phone dialer's built-in Call Recording and link its folder via SAF"
                    ),
                    callRecordingPathHint = "Recordings / Call"
                )
            }
        }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            openAppDetailsSettings(context)
        }
    }

    fun openAppDetailsSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}
