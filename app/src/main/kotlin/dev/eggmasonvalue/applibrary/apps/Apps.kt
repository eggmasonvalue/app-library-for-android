package dev.eggmasonvalue.applibrary.apps

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.os.Process

/** One launchable activity. Its identity is the component; [key] is the form we store. */
class App(
    val info: LauncherActivityInfo,
) {
    val component: ComponentName = info.componentName
    val key: String = component.flattenToShortString()
    val label: String = info.label.toString()
    val packageName: String get() = component.packageName
    val installedAt: Long get() = info.firstInstallTime

    override fun equals(other: Any?) = other is App && other.key == key

    override fun hashCode() = key.hashCode()
}

val byLabel: Comparator<App> = compareBy(String.CASE_INSENSITIVE_ORDER) { it.label }

/** Every launcher activity for this user, except our own. */
fun Context.installedApps(): List<App> =
    getSystemService(LauncherApps::class.java)
        .getActivityList(null, Process.myUserHandle())
        .filter { it.componentName.packageName != packageName }
        .map(::App)

fun Context.launch(app: App) =
    getSystemService(LauncherApps::class.java).startMainActivity(app.component, Process.myUserHandle(), null, null)
