plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "uy.midosis.guardian"
    compileSdk = 35
    defaultConfig {
        applicationId = "uy.midosis.guardian"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "0.2-beta1"
    }
    buildFeatures { buildConfig = true }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
