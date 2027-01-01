#!/usr/bin/env python3
"""Add persistent background update checks and user-visible MUNYAR notifications."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "phonedive/android/app/src/main"
MAIN = APP / "java/app/phonedive/MainActivity.kt"
UPDATES = APP / "java/app/phonedive/Updates.kt"
GRADLE = ROOT / "phonedive/android/app/build.gradle.kts"

def replace_once(source: str, old: str, new: str, label: str) -> str:
    if new in source:
        return source
    if old not in source:
        raise SystemExit(f"Cannot apply {label}: source anchor not found")
    return source.replace(old, new, 1)

# WorkManager gives the update channel a persistent 12-hour network-constrained check,
# including when the user has closed the app. Android still controls notification permission.
gradle = GRADLE.read_text(encoding="utf-8")
dependency = '    implementation("androidx.work:work-runtime-ktx:2.10.5")'
if dependency not in gradle:
    gradle = replace_once(gradle, '    implementation("androidx.core:core-ktx:1.20.0")',
                          '    implementation("androidx.core:core-ktx:1.20.0")\n' + dependency,
                          "WorkManager dependency")
GRADLE.write_text(gradle, encoding="utf-8")

updates = UPDATES.read_text(encoding="utf-8")
imports = [
    "import android.Manifest",
    "import android.app.NotificationChannel",
    "import android.app.NotificationManager",
    "import android.app.PendingIntent",
    "import android.content.pm.PackageManager",
    "import androidx.core.app.NotificationManagerCompat",
    "import androidx.work.Constraints",
    "import androidx.work.ExistingPeriodicWorkPolicy",
    "import androidx.work.NetworkType",
    "import androidx.work.PeriodicWorkRequestBuilder",
    "import androidx.work.WorkManager",
    "import androidx.work.Worker",
    "import androidx.work.WorkerParameters",
    "import java.util.concurrent.TimeUnit",
]
anchor = "import android.app.Activity\n"
for imp in imports:
    if imp not in updates:
        updates = replace_once(updates, anchor, anchor + imp + "\n", f"import {imp}")

# Correct the redirect handling: OkHttp may follow the redirect, in which case Location is absent.
updates = updates.replace(
    'versionIn(it.header("location"))',
    'versionIn(it.request.url.toString()) ?: versionIn(it.header("location"))'
)

insert = r'''
    /** Synchronous worker entry point; called only from WorkManager's background thread. */
    internal fun latestBlocking(): String? = runCatching {
        Http.auth.newCall(Request.Builder().url(LATEST_URL).head().build()).execute().use { response ->
            versionIn(response.request.url.toString()) ?: versionIn(response.header("location"))
        }
    }.getOrNull()

    /** Schedule one durable network-aware check every 12 hours. */
    fun schedule(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<MunyarUpdateWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "munyar-release-update-check",
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** Posts once per release; Android notification permission is respected. */
    fun showUpdateNotification(context: Context, latest: String) {
        if (!isNewer(latest, BuildConfig.VERSION_NAME)) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val prefs = context.getSharedPreferences("munyar_update_notifications", Context.MODE_PRIVATE)
        if (prefs.getString("notified_version", null) == latest) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "munyar_app_updates"
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, context.getString(R.string.update_notification_channel), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val openApp = PendingIntent.getActivity(
            context, 7403,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            android.app.Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(context)
        }.setSmallIcon(R.drawable.ic_munyar_alert)
            .setContentTitle(context.getString(R.string.update_notification_title, latest))
            .setContentText(context.getString(R.string.update_notification_body))
            .setStyle(android.app.Notification.BigTextStyle().bigText(context.getString(R.string.update_notification_body)))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        manager.notify(7403, notification)
        prefs.edit().putString("notified_version", latest).apply()
    }
'''
anchor = '\n}\n\n/** Receives only Android\'s completion event for the download started by the user. */'
updates = replace_once(updates, anchor, "\n" + insert + anchor, "persistent updater and notification methods")

worker = r'''

/** Runs independently of the UI while the device has network access. */
class MunyarUpdateWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        val latest = Updates.latestBlocking() ?: return Result.retry()
        val laterVersion = runCatching { Prefs(applicationContext).laterVersion }.getOrNull()
        if (laterVersion != latest && Updates.isNewer(latest, BuildConfig.VERSION_NAME)) {
            Updates.showUpdateNotification(applicationContext, latest)
        }
        return Result.success()
    }
}
'''
if "class MunyarUpdateWorker" not in updates:
    updates = updates.rstrip() + worker + "\n"
UPDATES.write_text(updates, encoding="utf-8")

main = MAIN.read_text(encoding="utf-8")
main = replace_once(
    main,
    "        setContentView(frame)\n        setSettingsVisible(showingSettings, sync = false)",
    "        setContentView(frame)\n        Updates.schedule(this)\n        setSettingsVisible(showingSettings, sync = false)",
    "schedule background update checks",
)
old_check = '''            if (latest != null) {
                prefs.updateCheckedAt = now
                prefs.latestVersion = latest
                if (asked) prefs.laterVersion = ""
                renderUpdateCard()
            }'''
new_check = '''            if (latest != null) {
                prefs.updateCheckedAt = now
                prefs.latestVersion = latest
                if (asked) prefs.laterVersion = ""
                if (Updates.isNewer(latest, BuildConfig.VERSION_NAME)) {
                    requestUpdateNotificationPermissionIfNeeded(latest)
                    Updates.showUpdateNotification(this@MainActivity, latest)
                }
                renderUpdateCard()
            }'''
main = replace_once(main, old_check, new_check, "notify when a new version is found")
permission_method = '''    private fun requestUpdateNotificationPermissionIfNeeded(latest: String) {
        if (Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) return
        val state = getSharedPreferences("munyar_update_notifications", MODE_PRIVATE)
        if (state.getBoolean("permission_requested", false)) return
        state.edit().putBoolean("permission_requested", true).apply()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7402)
    }

'''
main = replace_once(
    main,
    "    private fun renderUpdateCard() {",
    permission_method + "    private fun renderUpdateCard() {",
    "notification permission request",
)
main = replace_once(
    main,
    'startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updates.APK_URL)))',
    'Updates.downloadAndInstall(this@MainActivity)',
    "in-app update installer action",
)
# If the user grants notification access, show the already-discovered release immediately.
permission_anchor = '''        if (requestCode == REQ_SETUP_MIC &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        ) {
            // Android does not show the dialog again after a permanent refusal.
            micBlocked = true
        }
        refresh()'''
permission_replacement = '''        if (requestCode == REQ_SETUP_MIC &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        ) {
            // Android does not show the dialog again after a permanent refusal.
            micBlocked = true
        }
        if (requestCode == 7402 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            prefs.latestVersion.takeIf { Updates.isNewer(it, BuildConfig.VERSION_NAME) }?.let {
                Updates.showUpdateNotification(this, it)
            }
        }
        refresh()'''
main = replace_once(main, permission_anchor, permission_replacement, "notification permission result")
MAIN.write_text(main, encoding="utf-8")

# Add localized notification strings without disturbing existing resources.
strings = {
    "values/strings.xml": '''    <string name="update_notification_channel">MUNYAR updates</string>
    <string name="update_notification_title">MUNYAR BRAIN %1$s is available</string>
    <string name="update_notification_body">A new version is ready. Open MUNYAR to download and install it over your current version.</string>
''',
    "values-ar/strings.xml": '''    <string name="update_notification_channel">تحديثات MUNYAR</string>
    <string name="update_notification_title">يتوفر MUNYAR BRAIN %1$s</string>
    <string name="update_notification_body">يتوفر إصدار جديد. افتح MUNYAR لتنزيله وتثبيته فوق الإصدار الحالي.</string>
'''
}
for relative, block in strings.items():
    path = APP / "res" / relative
    xml = path.read_text(encoding="utf-8")
    if 'name="update_notification_channel"' not in xml:
        xml = xml.replace("</resources>", block + "</resources>")
        path.write_text(xml, encoding="utf-8")

# Sanity checks for idempotency and required hooks.
updates = UPDATES.read_text(encoding="utf-8")
main = MAIN.read_text(encoding="utf-8")
checks = {
    "background WorkManager schedule": "Updates.schedule(this)" in main,
    "12-hour worker": "PeriodicWorkRequestBuilder<MunyarUpdateWorker>(12, TimeUnit.HOURS)" in updates,
    "worker network constraint": "NetworkType.CONNECTED" in updates,
    "system update notification": "manager.notify(7403, notification)" in updates,
    "Android 13 permission respected": "POST_NOTIFICATIONS" in updates and "requestUpdateNotificationPermissionIfNeeded" in main,
    "release redirect fallback": 'versionIn(it.request.url.toString())' in updates,
    "update notification localized": all('name="update_notification_title"' in (APP / "res" / p).read_text(encoding="utf-8") for p in strings),
    "update installs through Android": "Updates.downloadAndInstall(this@MainActivity)" in main,
    "worker class present": "class MunyarUpdateWorker" in updates,
    "work dependency": "androidx.work:work-runtime-ktx:2.10.5" in GRADLE.read_text(encoding="utf-8"),
}
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("MUNYAR online update verification failed: " + ", ".join(failed))
print("MUNYAR background update checks and localized notifications configured.")
