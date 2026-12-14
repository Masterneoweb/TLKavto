import java.util.Properties

plugins {
    id("com.android.application")
}

android {
    namespace = "com.tgchannel.auto"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.tgchannel.auto"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "1.3"
        buildConfigField("String", "UPDATE_REPO", "\"${project.findProperty("updateRepo") ?: ""}\"")
    }

    // Ключ подписи релизов лежит в signing/ (в git не попадает). Все релизы подписаны им,
    // поэтому обновления ставятся поверх. Без этого файла (чужая сборка) — обычная отладочная подпись.
    val keyProps = rootProject.file("signing/keystore.properties")
    signingConfigs {
        if (keyProps.exists()) {
            val p = Properties().apply { keyProps.inputStream().use { load(it) } }
            create("release") {
                storeFile = rootProject.file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures {
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("androidx.lifecycle:lifecycle-livedata:2.8.7")
    implementation("androidx.car.app:app:1.7.0") // CarConnection: узнать, что подключён Android Auto
    testImplementation("junit:junit:4.13.2")
}
