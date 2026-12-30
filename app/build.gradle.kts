plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    id("org.jetbrains.kotlin.kapt")
}

dependencies {
    implementation("androidx.activity:activity-ktx:1.10.0")
    implementation(libs.kxml2)
    implementation("io.github.reandroid:ARSCLib:1.4.0")
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    kapt(libs.room.compiler)
    testImplementation("junit:junit:4.13.2")
}

kapt {
    correctErrorTypes = true
}

android {
    namespace = "com.revanss.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.revanss.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}
