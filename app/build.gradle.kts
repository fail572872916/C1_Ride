plugins { id("com.android.application") }

// dev-tts has no public Maven artifact. Keep its authorized AAR local, outside Git.
// API contract: https://gitee.com/Weli572872916/dev-tts/blob/main/docs/INTEGRATION.md
// An external SDK can also be supplied with -PdevTtsAar=/path/to/speech-broadcast-1.0.0.aar.
val suppliedDevTtsAar = providers.gradleProperty("devTtsAar")
val devTtsAar = file(suppliedDevTtsAar.orElse("libs/speech-broadcast-1.0.0.aar").get())
require(!suppliedDevTtsAar.isPresent || devTtsAar.isFile) {
    "The devTtsAar property must point to the supplied SpeechBroadcastKit AAR."
}
android {
    namespace = "cn.c1ride.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "cn.c1ride.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "0.4.1"
        buildConfigField("boolean", "DEV_TTS_INCLUDED", devTtsAar.isFile.toString())
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { buildConfig = true }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    lint { abortOnError = true }
}
dependencies {
    implementation(files("libs/sherpa-onnx-2.0.2.aar"))
    if (devTtsAar.isFile) {
        implementation(files(devTtsAar))
        implementation(platform("org.jetbrains.kotlin:kotlin-bom:2.0.21"))
        implementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.6.4")
    } else {
        implementation(platform("org.jetbrains.kotlin:kotlin-bom:1.8.22"))
    }
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
