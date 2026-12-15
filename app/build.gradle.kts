plugins { id("com.android.application") }
android {
    namespace = "app.moviebox.mobile"
    compileSdk { version = release(36) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "app.moviebox.mobile"
        minSdk = 26
        targetSdk = 35
        versionCode = 31
        versionName = "0.8.1"
        buildConfigField("String", "ENGINE_VERSION", "\"0.1.31\"")
        buildConfigField("String", "ENGINE_COMMIT", "\"b2fdf9b6c8d3a68224b3b2449d032df8fa234ee8\"")
        buildConfigField("String", "UPDATE_REPOSITORY", "\"${providers.gradleProperty("updateRepository").getOrElse("SayemXx/cubox-chill")}\"")
        testInstrumentationRunner = providers.gradleProperty("testRunner").getOrElse("app.moviebox.mobile.SmokeInstrumentation")
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    packaging { jniLibs { useLegacyPackaging = false } }
}
dependencies {
    implementation("androidx.recyclerview:recyclerview:1.3.0")
    implementation("androidx.media3:media3-exoplayer:1.9.0")
    implementation("androidx.media3:media3-exoplayer-hls:1.9.0")
    implementation("androidx.media3:media3-exoplayer-dash:1.9.0")
    implementation("androidx.media3:media3-ui:1.9.0")
    implementation("androidx.media3:media3-database:1.9.0")
    implementation("androidx.core:core:1.17.0")
    testImplementation("junit:junit:4.13.2")
}
