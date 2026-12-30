plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.vanniktech.maven.publish)
}

description = "High-performance native ZXing-C++ decoder engine for com.yzq.zxing."

android {
    namespace = "com.yzq.zxing.zxingcpp"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    api(project(":zxing-core"))
    implementation(libs.zxing.cpp.android)
}
