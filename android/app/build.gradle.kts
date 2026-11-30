plugins {
    id("com.android.application")
}

android {
    namespace = "com.hrivibe.desk"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.hrivibe.desk"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // signed with the local debug key so the APK installs straight from WhatsApp / Drive
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
