package nl.ndat.tvlauncher.data.resolver

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.ResolveInfoFlags
import android.content.pm.ResolveInfo
import android.os.Build
import nl.ndat.tvlauncher.BuildConfig
import nl.ndat.tvlauncher.data.sqldelight.App
import nl.ndat.tvlauncher.data.web.WebShortcuts

class AppResolver {
	companion object {
		private val launcherCategories = arrayOf(
			Intent.CATEGORY_LEANBACK_LAUNCHER,
			Intent.CATEGORY_LAUNCHER,
		)

		const val APP_ID_PREFIX = "app:"
	}

	fun getApplication(context: Context, packageId: String): App? {
		val packageManager = context.packageManager

		return launcherCategories
			.map { category ->
				val intent = Intent(Intent.ACTION_MAIN, null)
					.addCategory(category)
					.setPackage(packageId)
				packageManager.queryIntentActivities(intent)
			}
			.flatten()
			.distinctBy { it.activityInfo.packageName }
			.map { it.toApp(packageManager) }
			.firstOrNull { it.isLaunchable }
	}

	fun getApplications(context: Context): List<App> {
		val packageManager = context.packageManager

		return launcherCategories
			.map { category ->
				val intent = Intent(Intent.ACTION_MAIN, null).addCategory(category)
				packageManager.queryIntentActivities(intent)
			}
			.flatten()
			.distinctBy { it.activityInfo.packageName }
			.map { it.toApp(packageManager) }
			.filter { it.isLaunchable } + WebShortcuts.toApps(context)
	}

	private fun PackageManager.queryIntentActivities(intent: Intent) = when {
		Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
			queryIntentActivities(intent, ResolveInfoFlags.of(0L))

		else ->
			queryIntentActivities(intent, 0)
	}

	private val App.isLaunchable get() = launchIntentUriDefault != null || launchIntentUriLeanback != null

	// Some Amazon screens (e.g. the profile picker) need a permission this launcher can't have
	private fun PackageManager.canLaunch(intent: Intent): Boolean {
		val activity = resolveActivity(intent, 0)?.activityInfo ?: return false
		if (activity.packageName == BuildConfig.APPLICATION_ID) return true
		val permission = activity.permission
		return activity.exported && (permission.isNullOrEmpty() ||
			checkPermission(permission, BuildConfig.APPLICATION_ID) == PackageManager.PERMISSION_GRANTED)
	}

	private fun ResolveInfo.toApp(packageManager: PackageManager) = App(
		id = "$APP_ID_PREFIX${activityInfo.packageName}",

		displayName = activityInfo.loadLabel(packageManager).toString(),
		packageName = activityInfo.packageName,

		launchIntentUriDefault = packageManager.getLaunchIntentForPackage(activityInfo.packageName)
			?.takeIf { packageManager.canLaunch(it) }?.toUri(0),
		launchIntentUriLeanback = packageManager.getLeanbackLaunchIntentForPackage(activityInfo.packageName)
			?.takeIf { packageManager.canLaunch(it) }?.toUri(0),

		favoriteOrder = null,
	)
}
