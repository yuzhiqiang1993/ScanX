plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.vanniktech.maven.publish)
}

description = "Drop-in View scanner components, CaptureActivity, and ActivityResultContract for ScanX."

android {
    namespace = "com.yzq.scanx.view"
    resourcePrefix = "scanx_"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    api(project(":scanx-core"))

    implementation(libs.camerax.view)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
