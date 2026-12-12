rootProject.name = "SamsungMusicX"

pluginManagement {
    repositories {
        gradlePluginPortal()
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        google()
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/MorpheApp/registry")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.key").orNull ?: System.getenv("GITHUB_TOKEN")
            }
        }
        maven { url = uri("https://jitpack.io") }
    }
}

plugins {
    id("app.morphe.patches") version "2.1.0"
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

gradle.settingsEvaluated {
    val repos = dependencyResolutionManagement.repositories
    val gcs = repos.maven {
        url = uri("https://maven-central.storage-download.googleapis.com/maven2")
    }
    repos.remove(gcs)
    repos.add(0, gcs)
}

settings {
    extensions {
        defaultNamespace = "dev.vortexnode.samsungmusicx.extension"
        proguardFiles(rootProject.projectDir.resolve("extensions/proguard-rules.pro").toString())
    }
}
