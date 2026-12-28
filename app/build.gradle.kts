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
        buildConfigField("String", "BACKUP_URL", "\"https://smartsur-backup-api.sksobuj7171.workers.dev\"")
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
        debug {
            // পরীক্ষায় নিজের কম্পিউটারের server
            System.getenv("BACKUP_URL")?.takeIf { it.isNotEmpty() }?.let { buildConfigField("String", "BACKUP_URL", "\"$it\"") }
        }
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
    }
}

dependencies {
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    // ফোনের গান ও রেডিও চালানো, লক স্ক্রিন ও হেডফোনের নিয়ন্ত্রণ (Google Media3)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("com.google.guava:guava:33.0.0-android")
    implementation("androidx.media:media:1.7.0")
    // পুরোনো kotlin-stdlib-jdk7/8 একই class দুবার না আনার জন্য
    implementation(platform("org.jetbrains.kotlin:kotlin-bom:1.8.22"))
    // Google sign in (YouTube account)
    implementation("com.google.android.gms:play-services-auth:21.3.0")
}
