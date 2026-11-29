plugins { id("com.android.application") }
android {
    namespace = "cn.c1ride.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "cn.c1ride.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.2.2"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { buildConfig = true }
    buildTypes { release { isMinifyEnabled = false } }
    lint { abortOnError = true }
}
dependencies {
    implementation(files("libs/sherpa-onnx-2.0.2.aar"))
    implementation(platform("org.jetbrains.kotlin:kotlin-bom:1.8.22"))
    implementation("androidx.activity:activity:1.9.3")
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
