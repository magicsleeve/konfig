pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "konfig"

include("plugins:gradle", "plugins:maven", "runtime")
project(":plugins:gradle").name = "konfig-gradle-plugin"
