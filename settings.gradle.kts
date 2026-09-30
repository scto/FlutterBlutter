pluginManagement {
    repositories {
        // Google Maven / Gradle Plugin Portal are not directly reachable in this network;
        // route through Aliyun mirrors. See ~/.gradle/init.d/aliyun-mirror.gradle too.
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        google()
        mavenCentral()
    }
}

rootProject.name = "FlutterBlutter"

// App
include(":app")

// Core layer
include(":core:model")
include(":core:common")
include(":core:database")
include(":core:files")

// Engine layer
include(":engine:api")
include(":engine:native")
