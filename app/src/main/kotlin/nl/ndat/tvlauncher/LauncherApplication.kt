package nl.ndat.tvlauncher

import android.app.Application
import android.os.Handler
import android.os.Looper
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.imageLoader
import coil.memory.MemoryCache
import coil.util.DebugLogger
import nl.ndat.tvlauncher.cast.CastReceiverService
import nl.ndat.tvlauncher.service.HomeOverride
import nl.ndat.tvlauncher.service.PrivateDnsGuard
import nl.ndat.tvlauncher.service.ResumeController
import nl.ndat.tvlauncher.data.DatabaseContainer
import nl.ndat.tvlauncher.data.repository.AppRepository
import nl.ndat.tvlauncher.data.repository.ChannelRepository
import nl.ndat.tvlauncher.data.repository.InputRepository
import nl.ndat.tvlauncher.data.resolver.AppResolver
import nl.ndat.tvlauncher.data.resolver.ChannelResolver
import nl.ndat.tvlauncher.data.resolver.InputResolver
import nl.ndat.tvlauncher.data.suggestion.PlutoSource
import nl.ndat.tvlauncher.data.suggestion.SuggestionRepository
import nl.ndat.tvlauncher.data.search.SearchRepository
import nl.ndat.tvlauncher.data.suggestion.TmdbSource
import nl.ndat.tvlauncher.ui.tab.apps.AppsTabViewModel
import nl.ndat.tvlauncher.ui.tab.home.HomeTabViewModel
import nl.ndat.tvlauncher.util.DefaultLauncherHelper
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import timber.log.Timber

private val launcherModule = module {
	single { DefaultLauncherHelper(get()) }

	single { AppRepository(get(), get(), get()) }
	single { AppResolver() }

	single { ChannelRepository(get(), get(), get()) }
	single { ChannelResolver() }

	single { InputRepository(get(), get(), get()) }
	single { InputResolver() }

	single { PlutoSource(get()) }
	single { TmdbSource(get()) }
	single { SuggestionRepository(get(), get()) }
	single { SearchRepository(get(), get(), get()) }

	viewModel { HomeTabViewModel(get(), get(), get()) }
	viewModel { AppsTabViewModel(get()) }
}

private val databaseModule = module {
	// Create database(s)
	single { DatabaseContainer(get()) }
}

class LauncherApplication : Application(), ImageLoaderFactory {
	override fun onCreate() {
		super.onCreate()

		Timber.plant(Timber.DebugTree())

		startKoin {
			androidLogger(level = if (BuildConfig.DEBUG) Level.DEBUG else Level.INFO)
			androidContext(this@LauncherApplication)

			modules(launcherModule, databaseModule)
		}

		// TV startup with a wrong clock: don't let the private DNS block the time sync
		PrivateDnsGuard.start(this)

		// Watches the TV waking up, to bring back what was on screen
		ResumeController.attach(this)

		// Réception de l'écran du PC : démarre avec le launcher (y compris au démarrage de la TV) si activée
		CastReceiverService.sync(this)

		// Démarrage de la TV : le processus est lancé par BOOT_COMPLETED. Si Fire OS a coupé le service
		// « Accueil TV Launcher », le rallumer ; il ouvrira alors le launcher par-dessus l'accueil Amazon.
		HomeOverride.restoreServiceIfNeeded(this)

		// If the service is listed but the system never binds it (dead binding after a busy startup),
		// check again once the normal binding should have happened
		Handler(Looper.getMainLooper()).postDelayed({ HomeOverride.restoreServiceIfNeeded(this) }, 20_000L)
	}

	override fun newImageLoader() = ImageLoader.Builder(this)
		.memoryCache { MemoryCache.Builder(this).maxSizeBytes(IMAGE_MEMORY_CACHE_BYTES).build() }
		// Only used for images without transparency
		.allowRgb565(true)
		.apply { if (BuildConfig.DEBUG) logger(DebugLogger()) }
		.build()

	override fun onTrimMemory(level: Int) {
		super.onTrimMemory(level)
		// Launcher hidden: posters reload quickly from the disk cache
		if (level >= TRIM_MEMORY_UI_HIDDEN) imageLoader.memoryCache?.clear()
	}

	private companion object {
		const val IMAGE_MEMORY_CACHE_BYTES = 12 * 1024 * 1024
	}
}
