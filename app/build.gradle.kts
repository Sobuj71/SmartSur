plugins {
    id("com.android.application")
}

android {
    namespace = "com.sobuj.smartsur"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sobuj.smartsur"
        minSdk = 24
        targetSdk = 34
        versionCode = (System.getenv("APP_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("APP_VERSION_NAME") ?: "0.1.0"
        // YouTube Data API key: GitHub secret YOUTUBE_API_KEY থেকে আসে
        val ytKey = System.getenv("YOUTUBE_API_KEY") ?: ""
        buildConfigField("String", "YOUTUBE_API_KEY", "\"$ytKey\"")
    }

    defaultConfig {
        // আপডেট ফাইল খোলার চাবি; শুধু release workflow দেয়
        buildConfigField("String", "UPDATE_KEY", "\"${System.getenv("UPDATE_KEY") ?: ""}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            // GitHub Actions থেকে স্থায়ী key আসে। key না থাকলে debug key-তে সাইন হয়।
            System.getenv("SMARTSUR_KEYSTORE")?.let { ks ->
                storeFile = file(ks)
                storePassword = System.getenv("SMARTSUR_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SMARTSUR_KEY_ALIAS")
                keyPassword = System.getenv("SMARTSUR_KEYSTORE_PASSWORD")
                storeType = System.getenv("SMARTSUR_STORE_TYPE") ?: "PKCS12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (System.getenv("SMARTSUR_KEYSTORE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
}

packaging {
        resources {
            excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
        }
    }
dependencies {
    // পুরোনো kotlin-stdlib-jdk7/8 একই class দুবার না আনার জন্য
    implementation(platform("org.jetbrains.kotlin:kotlin-bom:1.8.22"))
    // Google sign in (YouTube account)
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    // Native ExoPlayer (Media3) - No YouTube logo / clean PiP
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    // NewPipeExtractor to fetch direct YouTube stream URLs
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.24.4")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.2")
}
