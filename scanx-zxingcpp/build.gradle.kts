plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.vanniktech.maven.publish)
}

description = "High-performance native ZXing-C++ decoder engine for ScanX."

android {
    namespace = "com.yzq.scanx.zxingcpp"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    api(project(":scanx-core"))
    implementation(libs.zxing.cpp.android)
}
