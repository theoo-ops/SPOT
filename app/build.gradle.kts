plugins {
    alias(libs.plugins.android.application)
    // AGP 9 compiles Kotlin itself; only the Compose compiler plugin is added.
    alias(libs.plugins.kotlin.compose)
    // Reads MAPS_API_KEY from local.properties (not committed) and injects it into the manifest.
    alias(libs.plugins.secrets)
    // Reads app/google-services.json (from the Firebase console) so Firebase knows which project to use.
    alias(libs.plugins.google.services)
}

secrets {
    // Committed fallback so the project still builds without a key (the map is blank then).
    defaultPropertiesFileName = "local.defaults.properties"
}

android {
    namespace = "com.example.spot"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.spot"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Help -> Contact support. Set SUPPORT_EMAIL in gradle.properties (no code change needed).
        val supportEmail = providers.gradleProperty("SUPPORT_EMAIL").getOrElse("support@example.com")
        require(Regex("""^[^\s@"]+@[^\s@"]+\.[^\s@"]+$""").matches(supportEmail)) {
            "SUPPORT_EMAIL in gradle.properties is not an email address: $supportEmail"
        }
        buildConfigField("String", "SUPPORT_EMAIL", "\"$supportEmail\"")
    }

    buildTypes {
        release {
            optimization {
                enable = true
                // No packageScope: R8's partial mode (optimize only androidx/kotlin/kotlinx)
                // moved Kotlin stdlib classes away from a package-private parent and crashed
                // on launch with IllegalAccessError. Whole-app R8 is the well-tested path.
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true // BuildConfig.SUPPORT_EMAIL
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.maps.compose)
    implementation(libs.play.services.maps)
    implementation(libs.play.services.location)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    // Google sign-in: Credential Manager + its Google Play services provider + the Google ID token types.
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp) // Coil 3 loads https URLs only with a network module

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
