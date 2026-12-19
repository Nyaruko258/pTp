import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// 发布签名：从项目根目录 keystore.properties 读取（该文件不入库）。
// 未提供时使用默认 debug 签名，保证本地可直接构建；正式上架前按模板填入自己的密钥即可自动启用。
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists()

android {
    namespace = "com.example.ptp"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.ptp"
        minSdk = 33
        targetSdk = 37
        versionCode = 13
        versionName = "4.1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (hasReleaseKeystore) {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // 正式版：启用 R8 代码压缩与资源压缩，减小包体并移除未使用代码
            optimization {
                enable = true
            }
            isShrinkResources = true
            isDebuggable = false
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    sourceSets {
        getByName("main") {
            res {
                directories.add("src\\main\\res")
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.constraintlayout)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.material)
    testImplementation(libs.junit)
    // 本地 JVM 单测中 org.json 是 Android SDK 的 stub，需引入真实实现供 TransferStore 测试使用
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
