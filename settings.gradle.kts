pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ScanX"

include(
    ":scanx-core",
    ":scanx-view",
    ":scanx-compose",
    ":scanx-zxingcpp",
    ":scanx-mlkit",
    ":app",
)
