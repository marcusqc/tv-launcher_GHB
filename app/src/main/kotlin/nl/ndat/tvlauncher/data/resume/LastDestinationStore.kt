package nl.ndat.tvlauncher.data.resume

import android.content.Context
import android.content.Intent
import androidx.core.content.edit

enum class DestinationKind { APP, PROGRAM, INPUT }

/** What to do with the last destination after the TV restarts (power cut, update...). */
enum class BootPolicy { DISABLED, PROMPT, AUTO }

data class LastDestination(
	val kind: DestinationKind,
	val packageName: String?,
	val intentUri: String,
	val label: String?,
)

/**
 * Last app, program or input opened from the launcher, and the "resume" settings.
 * Kept on disk so it survives a power cut.
 */
object LastDestinationStore {
	private const val PREFERENCES = "last_destination_store"

	private const val KEY_KIND = "kind"
	private const val KEY_PACKAGE = "package_name"
	private const val KEY_INTENT_URI = "intent_uri"
	private const val KEY_LABEL = "label"
	private const val KEY_LEFT = "left"

	private const val KEY_RESUME_ON_WAKE = "resume_on_wake"
	private const val KEY_BOOT_POLICY = "boot_policy"

	fun record(context: Context, kind: DestinationKind, intent: Intent, label: String?) = prefs(context).edit {
		putString(KEY_KIND, kind.name)
		putString(KEY_PACKAGE, intent.`package` ?: intent.component?.packageName)
		putString(KEY_INTENT_URI, intent.toUri(Intent.URI_INTENT_SCHEME))
		putString(KEY_LABEL, label)
		putBoolean(KEY_LEFT, false)
	}

	fun read(context: Context): LastDestination? {
		val prefs = prefs(context)
		val kind = DestinationKind.entries.firstOrNull { it.name == prefs.getString(KEY_KIND, null) } ?: return null
		val intentUri = prefs.getString(KEY_INTENT_URI, null) ?: return null
		return LastDestination(
			kind = kind,
			packageName = prefs.getString(KEY_PACKAGE, null),
			intentUri = intentUri,
			label = prefs.getString(KEY_LABEL, null),
		)
	}

	/** True when the user came back to the launcher after opening the destination. */
	fun isLeft(context: Context): Boolean = prefs(context).getBoolean(KEY_LEFT, true)

	fun markLeft(context: Context) {
		if (!isLeft(context)) prefs(context).edit { putBoolean(KEY_LEFT, true) }
	}

	fun clear(context: Context) = prefs(context).edit {
		for (key in listOf(KEY_KIND, KEY_PACKAGE, KEY_INTENT_URI, KEY_LABEL, KEY_LEFT)) remove(key)
	}

	fun isResumeOnWakeEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_RESUME_ON_WAKE, true)

	fun setResumeOnWakeEnabled(context: Context, enabled: Boolean) =
		prefs(context).edit { putBoolean(KEY_RESUME_ON_WAKE, enabled) }

	fun getBootPolicy(context: Context): BootPolicy =
		BootPolicy.entries.firstOrNull { it.name == prefs(context).getString(KEY_BOOT_POLICY, null) } ?: BootPolicy.PROMPT

	fun setBootPolicy(context: Context, policy: BootPolicy) =
		prefs(context).edit { putString(KEY_BOOT_POLICY, policy.name) }

	private fun prefs(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
