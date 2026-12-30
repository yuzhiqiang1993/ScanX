plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.vanniktech.maven.publish)
}

description = "Jetpack Compose native barcode scanner backed by CameraXViewfinder for com.yzq.zxing."

android {
    namespace = "com.yzq.zxing.compose"

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    api(project(":zxing-core"))

    implementation(libs.camerax.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
}
