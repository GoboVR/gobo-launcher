plugins {
    id("com.android.application")
}

val launcherAppName = providers.gradleProperty("LAUNCHER_APP_NAME").orElse("OpenHome").get()
val launcherApplicationId = providers.gradleProperty("LAUNCHER_APPLICATION_ID").orElse("org.gobovr.openhome").get()

android {
    namespace = "org.gobovr.openhome"
    compileSdk = 37

    defaultConfig {
        applicationId = launcherApplicationId
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "0.3.0"

        manifestPlaceholders["appLabel"] = launcherAppName
        buildConfigField("String", "APP_LABEL", "\"${launcherAppName.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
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

    buildFeatures {
        aidl = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.activity:activity-ktx:1.11.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20251224")
}
