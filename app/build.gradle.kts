plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "br.com.mpimpressao"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.mpimpressao"
        minSdk = 23
        targetSdk = 32
        versionCode = 2
        versionName = "1.1"
    }
}
