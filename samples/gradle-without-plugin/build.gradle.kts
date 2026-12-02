plugins {
    application
}

group = "org.example"
version = "1.0-SNAPSHOT"

repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("io.github.magicsleeve:konfig-runtime:0.1.0-SNAPSHOT")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

application {
    mainClass.set("org.example.plain.PlainMain")
}

tasks.named<JavaExec>("run") {
    environment("DB_PASSWORD", "from-environment")
}
