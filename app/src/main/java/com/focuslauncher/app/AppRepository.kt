package com.focuslauncher.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore

data class AppInfo(
    val label: String,
    val packageName: String,
    val activityName: String
) {
    val key: String get() = "$packageName/$activityName"
}

object AppRepository {

    /** All installed, launchable apps (label overrides applied), regardless of hidden state. */
    fun getInstalledApps(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(intent, 0)
        val selfPackage = context.packageName

        return resolveInfos
            .asSequence()
            .filter { it.activityInfo.packageName != selfPackage }
            .map { ri ->
                AppInfo(
                    label = ri.loadLabel(pm).toString(),
                    packageName = ri.activityInfo.packageName,
                    activityName = ri.activityInfo.name
                )
            }
            .distinctBy { it.key }
            .map { app ->
                AppLabelStore.getCustomLabel(context, app.key)?.let { app.copy(label = it) } ?: app
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    fun findByKey(apps: List<AppInfo>, key: String): AppInfo? = apps.firstOrNull { it.key == key }

    /**
     * Disables the transition animation for the activity switch that was just triggered by
     * [Context.startActivity] above — without this, opening an app still plays the system's
     * default slide/fade even though our own activity's window-animation style is suppressed,
     * since that style only governs transitions the system initiates on its own (task-to-front
     * on Home/back), not ones our code explicitly starts.
     */
    @Suppress("DEPRECATION")
    private fun suppressTransition(context: Context) {
        (context as? Activity)?.overridePendingTransition(0, 0)
    }

    fun launchApp(context: Context, appInfo: AppInfo) {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(appInfo.packageName, appInfo.activityName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            context.startActivity(intent)
            suppressTransition(context)
        } catch (e: PackageManager.NameNotFoundException) {
            // App was uninstalled between query and launch; ignore.
        } catch (e: ActivityNotFoundException) {
            // Same race as above, different exception shape on some OEMs.
        }
    }

    /** Default swipe-left action: jump straight into the device's default camera app. */
    fun launchCamera(context: Context) {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            suppressTransition(context)
        } catch (e: ActivityNotFoundException) {
            // No camera app available; nothing to do.
        }
    }

    /** Default swipe-right action: open the device's default contacts app. */
    fun launchContacts(context: Context) {
        val intent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            suppressTransition(context)
        } catch (e: ActivityNotFoundException) {
            // No contacts app available; nothing to do.
        }
    }

    /** Opens the system uninstall confirmation for an app — apps can't silently uninstall each other. */
    fun requestUninstall(context: Context, appInfo: AppInfo) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:${appInfo.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
            suppressTransition(context)
        } catch (e: ActivityNotFoundException) {
            // No uninstaller available (e.g. a system app); nothing to do.
        }
    }

    /**
     * Swipe-down on the home screen should behave like it does everywhere else in the OS —
     * pulling the notification shade down. There's no public API for this; every custom
     * launcher reaches for the same reflection call against the hidden StatusBarManager,
     * gated by the normal (auto-granted) EXPAND_STATUS_BAR permission.
     */
    @SuppressLint("WrongConstant")
    fun expandNotifications(context: Context) {
        try {
            val statusBarService = context.getSystemService("statusbar")
            val statusBarManagerClass = Class.forName("android.app.StatusBarManager")
            val method = statusBarManagerClass.getMethod("expandNotificationsPanel")
            method.invoke(statusBarService)
        } catch (e: Exception) {
            // Reflection target varies by OEM/Android version; nothing to do if unavailable.
        }
    }
}
