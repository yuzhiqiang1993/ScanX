plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.vanniktech.maven.publish)
}

description = "Offline Google ML Kit barcode decoder engine for ScanX."

android {
    namespace = "com.yzq.scanx.mlkit"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    api(project(":scanx-core"))
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.kotlinx.coroutines.android)
}
