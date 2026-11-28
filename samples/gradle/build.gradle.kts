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

tasks.register<JavaExec>("runShop") {
    group = "application"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.example.shop.ShopMain")
    environment("DB_PASSWORD", "from-environment")
    environment("API_KEY", "prod-key")
}

tasks.named<JavaExec>("run") {
    environment("SERVER_PORT", "9090")
}
