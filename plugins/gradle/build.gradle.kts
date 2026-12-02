plugins {
    `java-gradle-plugin`
    id("com.gradle.plugin-publish")
}

dependencies {
    implementation(project(":runtime"))
    testImplementation(gradleTestKit())
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

gradlePlugin {
    website.set("https://github.com/magicsleeve/konfig")
    vcsUrl.set("https://github.com/magicsleeve/konfig.git")
    plugins {
        create("konfig") {
            id = "io.github.magicsleeve.konfig"
            implementationClass = "io.github.magicsleeve.konfig.gradle.KonfigGradlePlugin"
            displayName = "Konfig"
            description = "Validates konfig templates against configuration types at build time and generates configuration records and accessors"
            tags.set(listOf("configuration", "config", "yaml", "toml", "codegen", "validation"))
        }
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    manifest {
        attributes["Implementation-Version"] = project.version.toString()
    }
}
