plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.vanniktech.maven.publish)
}

description = "Offline Google ML Kit barcode decoder engine for com.yzq.zxing."

android {
    namespace = "com.yzq.zxing.mlkit"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    api(project(":zxing-core"))
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.kotlinx.coroutines.android)
}
