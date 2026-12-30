import com.android.build.gradle.LibraryExtension
import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.vanniktech.maven.publish) apply false
}

val libraryModules = setOf(
    "zxing-core",
    "zxing-view",
    "zxing-compose",
    "zxing-zxingcpp",
    "zxing-mlkit",
)

subprojects {
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }

    if (name in libraryModules) {
        pluginManager.withPlugin("com.android.library") {
            extensions.configure<LibraryExtension> {
                compileSdk = libs.versions.compileSdk.get().toInt()

                defaultConfig {
                    minSdk = libs.versions.minSdk.get().toInt()
                    consumerProguardFiles("consumer-rules.pro")
                }

                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_11
                    targetCompatibility = JavaVersion.VERSION_11
                }

                lint {
                    abortOnError = true
                    warningsAsErrors = false
                    checkDependencies = false
                }
            }
        }

        pluginManager.withPlugin("com.vanniktech.maven.publish") {
            extensions.configure<MavenPublishBaseExtension> {
                configure(
                    AndroidSingleVariantLibrary(
                        variant = "release",
                        sourcesJar = true,
                        publishJavadocJar = false,
                    )
                )

                val groupId = providers.gradleProperty("GROUP").get()
                val versionName = providers.gradleProperty("VERSION_NAME").get()
                coordinates(groupId, project.name, versionName)

                pom {
                    name.set(project.name)
                    description.set(
                        project.description ?: "Modern Android barcode scanning and generation library"
                    )
                    inceptionYear.set("2017")
                    url.set(providers.gradleProperty("POM_URL"))
                    licenses {
                        license {
                            name.set(providers.gradleProperty("POM_LICENCE_NAME"))
                            url.set(providers.gradleProperty("POM_LICENCE_URL"))
                            distribution.set(providers.gradleProperty("POM_LICENCE_DIST"))
                        }
                    }
                    developers {
                        developer {
                            id.set(providers.gradleProperty("POM_DEVELOPER_ID"))
                            name.set(providers.gradleProperty("POM_DEVELOPER_NAME"))
                            url.set(providers.gradleProperty("POM_DEVELOPER_URL"))
                        }
                    }
                    scm {
                        url.set(providers.gradleProperty("POM_SCM_URL"))
                        connection.set(providers.gradleProperty("POM_SCM_CONNECTION"))
                        developerConnection.set(providers.gradleProperty("POM_SCM_DEV_CONNECTION"))
                    }
                }

                publishToMavenCentral()

                val hasSigningConfig = providers.gradleProperty("signingInMemoryKey").isPresent ||
                    providers.gradleProperty("signing.keyId").isPresent ||
                    providers.gradleProperty("signing.gnupg.keyName").isPresent
                if (hasSigningConfig) {
                    signAllPublications()
                }
            }
        }
    }
}
