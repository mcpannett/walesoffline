plugins { id("com.android.application") }
android {
    namespace = "uk.walesoffline.app"
    compileSdk = 35
    defaultConfig { applicationId = "uk.walesoffline.fork"; minSdk = 29; targetSdk = 35; versionCode = 7; versionName = "2.3" }
    // Signed with this computer's debug key, but not debuggable.
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
// The phone's built-in AI (Gemini Nano). Text is summarised on the phone.
dependencies { implementation("com.google.mlkit:genai-summarization:1.0.0-beta1") }
