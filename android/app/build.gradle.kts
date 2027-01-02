plugins { id("com.android.application") }
android {
    namespace = "uk.walesoffline.app"
    compileSdk = 35
    defaultConfig { applicationId = "uk.walesoffline.fork"; minSdk = 29; targetSdk = 35; versionCode = 16; versionName = "3.01" }
    // Phones only, and compressed: the translator is large.
    defaultConfig { ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") } }
    packaging { jniLibs { useLegacyPackaging = true } }
    // Signed with this computer's debug key, but not debuggable.
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    // The phone's built-in AI (Gemini Nano): a written request, and a ready-made summary as the backup
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("com.google.mlkit:genai-summarization:1.0.0-beta1")
    implementation("com.google.mlkit:translate:17.0.3")  // English to Welsh, on the phone
}
