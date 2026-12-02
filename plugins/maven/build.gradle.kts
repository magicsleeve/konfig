import org.apache.tools.ant.filters.ReplaceTokens

plugins {
    `java-library`
    `maven-publish`
}

dependencies {
    implementation(project(":runtime"))
    compileOnly("org.apache.maven:maven-plugin-api:3.9.9")
    compileOnly("org.apache.maven:maven-core:3.9.9")
    compileOnly("javax.inject:javax.inject:1")
    testImplementation("org.apache.maven:maven-core:3.9.9")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("META-INF/maven/plugin.xml") {
        filter<ReplaceTokens>("tokens" to mapOf("version" to project.version.toString()))
    }
}

publishing {
    publications {
        create<MavenPublication>("mavenPlugin") {
            groupId = "io.github.magicsleeve"
            artifactId = "konfig-maven-plugin"
            from(components["java"])
            pom {
                packaging = "maven-plugin"
            }
        }
    }
}
