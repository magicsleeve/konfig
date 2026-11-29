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
    mainClass.set("org.example.declared.DeclaredMain")
}

tasks.named<JavaExec>("run") {
    environment("DB_PASSWORD", "from-environment")
}

tasks.register<JavaExec>("runGenerated") {
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.example.generated.GeneratedMain")
    environment("BATCH_API_TOKEN", "token-from-environment")
}
