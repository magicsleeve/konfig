plugins {
    id("io.github.emuggie.konfig")
    application
}

group = "org.example"
version = "1.0-SNAPSHOT"

repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("io.github.emuggie:konfig-runtime:0.1.0-SNAPSHOT")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

application {
    mainClass.set("org.example.Main")
}

tasks.named<JavaExec>("run") {
    environment("SERVER_HOST", "from-environment")
    environment("SERVER_PORT", "9090")
}
