package com.skydive.agent.executor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import com.skydive.agent.agent.AgentAction
import com.skydive.agent.agent.SettingsSection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExecutionResult(
    val success: Boolean,
    val message: String,
)

/**
 * Executes system-level Android intents and hardware utilities safely without requiring root.
 */
class AndroidActionExecutor(private val context: Context) {

    @Volatile
    private var torchEnabled: Boolean = false

    fun executeSystemAction(action: AgentAction): ExecutionResult {
        return when (action) {
            is AgentAction.OpenApp -> openApp(action.appQuery, action.packageName)
            is AgentAction.SetTimer -> setTimer(action.seconds, action.title)
            is AgentAction.SetAlarm -> setAlarm(action.hour, action.minute, action.title)
            is AgentAction.ToggleFlashlight -> toggleFlashlight(action.enabled)
            is AgentAction.OpenSettings -> openSettings(action.section)
            is AgentAction.DialNumber -> dialNumber(action.phoneNumber)
            is AgentAction.DraftSms -> draftSms(action.recipient, action.body)
            is AgentAction.DraftEmail -> draftEmail(action.recipient, action.subject, action.body)
            is AgentAction.SearchWeb -> searchWeb(action.query)
            is AgentAction.CopyText -> copyText(action.text)
            is AgentAction.ReadBattery -> readBattery()
            is AgentAction.ReadDateTime -> readDateTime()
            else -> ExecutionResult(false, "Not a system intent action.")
        }
    }

    private fun openApp(appQuery: String, explicitPkg: String?): ExecutionResult {
        val pm = context.packageManager
        val q = appQuery.trim().lowercase()

        // Direct system intents for Camera/Clock/Settings give the most reliable behavior across OEMs.
        when (q) {
            "camera" -> {
                val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (camIntent.resolveActivity(pm) != null) {
                    context.startActivity(camIntent)
                    return ExecutionResult(true, "Opened Camera.")
                }
            }
            "settings" -> return openSettings(SettingsSection.MAIN)
            "clock", "alarm", "timer" -> {
                val clockIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (clockIntent.resolveActivity(pm) != null) {
                    context.startActivity(clockIntent)
                    return ExecutionResult(true, "Opened Clock.")
                }
            }
        }

        if (!explicitPkg.isNullOrBlank()) {
            pm.getLaunchIntentForPackage(explicitPkg)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(it)
                return ExecutionResult(true, "Opened $appQuery.")
            }
        }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val aliases = expandAliases(q)
        val match = apps.firstOrNull { ri ->
            val label = ri.loadLabel(pm).toString().lowercase()
            val pkg = ri.activityInfo.packageName.lowercase()
            aliases.any { alias -> label == alias || pkg.endsWith(".$alias") }
        } ?: apps.firstOrNull { ri ->
            val label = ri.loadLabel(pm).toString().lowercase()
            val pkg = ri.activityInfo.packageName.lowercase()
            aliases.any { alias -> label.contains(alias) || pkg.contains(alias) }
        }

        return if (match != null) {
            val pkg = match.activityInfo.packageName
            val launch = pm.getLaunchIntentForPackage(pkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (launch != null) {
                context.startActivity(launch)
                ExecutionResult(true, "Opened ${match.loadLabel(pm)}.")
            } else {
                ExecutionResult(false, "Found ${match.loadLabel(pm)} but it cannot be launched.")
            }
        } else {
            ExecutionResult(false, "Could not find an installed app matching \"$appQuery\".")
        }
    }

    private fun expandAliases(q: String): List<String> = when (q) {
        "browser", "chrome", "web" -> listOf("chrome", "browser", "firefox", "brave", "edge", "samsung internet")
        "gallery", "photos" -> listOf("photos", "gallery")
        "phone", "dialer" -> listOf("phone", "dialer", "contacts")
        "messages", "sms" -> listOf("messages", "messaging", "sms")
        "mail", "email", "gmail" -> listOf("gmail", "email", "outlook", "mail")
        "maps", "map" -> listOf("maps", "google maps")
        "music" -> listOf("youtube music", "spotify", "music")
        "calc", "calculator" -> listOf("calculator", "calc")
        "notes" -> listOf("keep", "notes", "samsung notes")
        else -> listOf(q)
    }

    private fun setTimer(seconds: Int, title: String): ExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
            putExtra(AlarmClock.EXTRA_MESSAGE, title)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(intent, "Timer intent opened for ${seconds}s.", "No clock app found to set a timer.")
    }

    private fun setAlarm(hour: Int, minute: Int, title: String): ExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, title)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(
            intent,
            "Alarm prepared for %02d:%02d.".format(hour, minute),
            "No clock app found to set an alarm.",
        )
    }

    private fun toggleFlashlight(targetState: Boolean?): ExecutionResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cm.cameraIdList.firstOrNull { id ->
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return ExecutionResult(false, "This device does not expose a camera flashlight.")

        val next = targetState ?: !torchEnabled
        return runCatching {
            cm.setTorchMode(cameraId, next)
            torchEnabled = next
            ExecutionResult(true, if (next) "Flashlight turned on." else "Flashlight turned off.")
        }.getOrElse { err ->
            ExecutionResult(false, "Could not toggle flashlight: ${err.message ?: "unavailable"}.")
        }
    }

    private fun openSettings(section: SettingsSection): ExecutionResult {
        val action = when (section) {
            SettingsSection.WIFI -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            } else {
                Settings.ACTION_WIFI_SETTINGS
            }
            SettingsSection.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsSection.BATTERY -> Intent.ACTION_POWER_USAGE_SUMMARY
            SettingsSection.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
            SettingsSection.SOUND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Settings.Panel.ACTION_VOLUME
            } else {
                Settings.ACTION_SOUND_SETTINGS
            }
            SettingsSection.ACCESSIBILITY -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            SettingsSection.APPS -> Settings.ACTION_APPLICATION_SETTINGS
            SettingsSection.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            SettingsSection.MAIN -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startSafe(intent, "Opened ${section.name.lowercase()} settings.", "Could not open requested settings panel.")
    }

    private fun dialNumber(number: String): ExecutionResult {
        val clean = number.filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startSafe(intent, "Opened dialer for $clean.", "No dialer app available.")
    }

    private fun draftSms(recipient: String, body: String): ExecutionResult {
        val uri = Uri.parse("smsto:${Uri.encode(recipient)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(intent, "SMS draft opened for review.", "No messaging app found.")
    }

    private fun draftEmail(recipient: String, subject: String, body: String): ExecutionResult {
        val uri = Uri.parse("mailto:${Uri.encode(recipient)}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(intent, "Email draft opened for review.", "No email app found.")
    }

    private fun searchWeb(query: String): ExecutionResult {
        val uri = Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startSafe(intent, "Searching the web for \"$query\".", "No browser app found.")
    }

    private fun copyText(text: String): ExecutionResult {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Skydive", text))
        return ExecutionResult(true, "Copied to clipboard.")
    }

    private fun readBattery(): ExecutionResult {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, filter)
            ?: return ExecutionResult(false, "Battery status unavailable.")
        val level = batteryStatus.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryStatus.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = batteryStatus.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val tempTenths = batteryStatus.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        val tempC = tempTenths / 10.0
        val chargeLabel = if (charging) "charging" else "on battery"
        return ExecutionResult(true, "Battery is at $pct% ($chargeLabel, ${tempC}°C).")
    }

    private fun readDateTime(): ExecutionResult {
        val now = Date()
        val formatted = SimpleDateFormat("EEEE, d MMM yyyy 'at' h:mm a", Locale.getDefault()).format(now)
        return ExecutionResult(true, "It's $formatted.")
    }

    private fun startSafe(intent: Intent, okMessage: String, failMessage: String): ExecutionResult {
        return runCatching {
            if (intent.resolveActivity(context.packageManager) == null) {
                return ExecutionResult(false, failMessage)
            }
            context.startActivity(intent)
            ExecutionResult(true, okMessage)
        }.getOrElse { err ->
            ExecutionResult(false, "$failMessage (${err.javaClass.simpleName})")
        }
    }
}
