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

rootProject.name = "zxing"

include(
    ":zxing-core",
    ":zxing-view",
    ":zxing-compose",
    ":zxing-zxingcpp",
    ":zxing-mlkit",
    ":app",
)
