plugins {
    `java-gradle-plugin`
}

dependencies {
    implementation(project(":runtime"))
    testImplementation(gradleTestKit())
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

gradlePlugin {
    plugins {
        create("konfig") {
            id = "io.github.magicsleeve.konfig"
            implementationClass = "io.github.magicsleeve.konfig.gradle.KonfigGradlePlugin"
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
