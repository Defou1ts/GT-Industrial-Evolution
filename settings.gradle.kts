pluginManagement {
    repositories {
        maven { url = uri("https://nexus.gtnewhorizons.com/repository/public/") }
        gradlePluginPortal()
        mavenCentral()
    }
}
plugins {
    id("com.gtnewhorizons.gtnhsettingsconvention") version("2.0.20")
}
rootProject.name = "GT-Industrial-Evolution"
