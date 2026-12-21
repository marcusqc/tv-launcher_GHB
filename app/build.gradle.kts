import java.util.Properties

plugins {
	alias(libs.plugins.android.app)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.sqldelight)
	alias(libs.plugins.kotlin.serialization)
}

val tmdbApiKey: String = Properties().run {
	rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
	getProperty("tmdb.apiKey", "").trim()
}

kotlin {
	jvmToolchain(libs.versions.java.jdk.get().toInt())
}

android {
	namespace = "nl.ndat.tvlauncher"
	compileSdk = libs.versions.android.compileSdk.get().toInt()

	defaultConfig {
		minSdk = libs.versions.android.minSdk.get().toInt()
		targetSdk = libs.versions.android.targetSdk.get().toInt()

		applicationId = "nl.ndat.tvlauncher"
		versionCode = 1_03_14
		// Same versionCode as 3.9.5 on purpose: either one can be installed over the other
		versionName = "3.11-test1_cld"

		// TMDB key for the home suggestions, from local.properties (tmdb.apiKey=...). Empty disables them.
		buildConfigField("String", "TMDB_API_KEY", "\"$tmdbApiKey\"")
	}

	buildTypes {
		release {
			// Smaller and faster than debug: code shrunk by R8 and compiled ahead of time by Android
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
			// Same key as debug: installs over the current version without losing favorites and settings
			signingConfig = signingConfigs.getByName("debug")
		}
	}

	buildFeatures {
		buildConfig = true
		compose = true
	}
}

sqldelight {
	databases {
		create("Database") {
			packageName.set("nl.ndat.tvlauncher.data.sqldelight")
			generateAsync.set(true)
		}
	}
}

dependencies {
	// System
	implementation(libs.bundles.androidx.core)
	implementation(libs.bundles.koin)
	implementation(libs.androidx.tvprovider)
	implementation(libs.timber)

	// Data
	implementation(libs.bundles.sqldelight)
	implementation(libs.kotlinx.serialization.json)

	// UI
	implementation(libs.bundles.androidx.compose)
	implementation(libs.androidx.activity)
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.appcompat)
	implementation(libs.androidx.navigation3.ui)
	implementation(libs.androidx.palette)
	implementation(libs.androidx.savedstate)
	implementation(libs.androidx.tv.material)
	implementation(libs.coil.compose)
	debugImplementation(libs.androidx.compose.ui.tooling)
}
