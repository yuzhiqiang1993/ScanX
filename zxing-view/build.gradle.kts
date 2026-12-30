plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.vanniktech.maven.publish)
}

description = "Drop-in View scanner components, CaptureActivity, and ActivityResultContract for com.yzq.zxing."

android {
    namespace = "com.yzq.zxing.view"
    resourcePrefix = "zxing_"

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    api(project(":zxing-core"))

    implementation(libs.camerax.view)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
