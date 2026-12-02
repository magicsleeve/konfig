plugins {
    `java-library`
    `maven-publish`
}

dependencies {
    api("jakarta.validation:jakarta.validation-api:3.0.2")
    api("com.fasterxml.jackson.core:jackson-databind:2.18.3")
    implementation("org.hibernate.validator:hibernate-validator:8.0.2.Final")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:2.18.3")
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-toml:2.18.3")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
    runtimeOnly("org.glassfish:jakarta.el:4.0.2")
}

tasks.test {
    useJUnitPlatform()
}

publishing {
    publications {
        create<MavenPublication>("runtime") {
            groupId = "io.github.magicsleeve"
            artifactId = "konfig-runtime"
            from(components["java"])
        }
    }
}
