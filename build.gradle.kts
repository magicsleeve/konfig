import com.vanniktech.maven.publish.MavenPublishBaseExtension

plugins {
    base
    id("com.vanniktech.maven.publish") version "0.37.0" apply false
    id("com.gradle.plugin-publish") version "2.2.1" apply false
}

allprojects {
    group = "io.github.magicsleeve"
    version = "0.0.1"
}

subprojects {
    apply(plugin = "java-library")

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(21))
        }
    }
}

project(":runtime") {
    apply(plugin = "com.vanniktech.maven.publish")

    extensions.configure<MavenPublishBaseExtension> {
        publishToMavenCentral()
        if (providers.gradleProperty("signingInMemoryKey").isPresent) {
            signAllPublications()
        }
        coordinates("io.github.magicsleeve", "konfig-runtime", version.toString())

        pom {
            name.set("konfig-runtime")
            description.set("Template-driven configuration loader for Java records with build-time and runtime validation")
            url.set("https://github.com/magicsleeve/konfig")
            licenses {
                license {
                    name.set("MIT License")
                    url.set("https://opensource.org/licenses/MIT")
                    distribution.set("repo")
                }
            }
            developers {
                developer {
                    id.set("magicsleeve")
                    name.set("magicsleeve")
                    url.set("https://github.com/magicsleeve")
                }
            }
            scm {
                url.set("https://github.com/magicsleeve/konfig")
                connection.set("scm:git:https://github.com/magicsleeve/konfig.git")
                developerConnection.set("scm:git:ssh://git@github.com/magicsleeve/konfig.git")
            }
        }
    }
}
