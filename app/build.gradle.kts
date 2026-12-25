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
    }
}
