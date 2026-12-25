plugins {
    id("com.android.application")
}

android {
    namespace = "com.sobuj.smartdmmusic"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sobuj.smartdmmusic"
        minSdk = 24
        targetSdk = 34
        versionCode = (System.getenv("APP_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("APP_VERSION_NAME") ?: "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
