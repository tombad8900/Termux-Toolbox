plugins {
    id("com.android.application")
}


android {
    namespace = "com.tombad8900.termuxtoolbox"
    compileSdk = 36
    defaultConfig { applicationId = "com.tombad8900.termuxtoolbox"; minSdk = 23; targetSdk = 35; versionCode = 1; versionName = "1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
