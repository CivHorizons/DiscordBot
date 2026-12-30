plugins {
    kotlin("jvm") version "2.3.0"
    application
    id("dev.detekt") version "2.0.0-alpha.8"
}

group = "net.civhorizons"
version = property("botVersion") as String

repositories {
    mavenCentral()
}

dependencies {
    implementation("net.dv8tion:JDA:6.8.0") {
        // Only used for voice
        exclude(module = "opus-java")
        exclude(module = "tink")
    }
    implementation("org.postgresql:postgresql:42.7.15")
    implementation("com.zaxxer:HikariCP:7.1.0")
    implementation("org.flywaydb:flyway-core:13.15.0")
    implementation("org.flywaydb:flyway-database-postgresql:13.15.0")
    implementation("ch.qos.logback:logback-classic:1.6.10")

    testImplementation(kotlin("test"))
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("io.mockk:mockk:1.14.13")
    testImplementation("org.testcontainers:testcontainers-postgresql:2.0.5")
}

kotlin {
    jvmToolchain(25)
}

application {
    mainClass = "net.civhorizons.discord.MainKt"
}

tasks.test {
    useJUnitPlatform {
        excludeTags("integration")
    }
}

val integrationTest = tasks.register<Test>("integrationTest") {
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath

    useJUnitPlatform {
        includeTags("integration")
    }
    shouldRunAfter(tasks.test)
}

tasks.check {
    dependsOn(integrationTest)
}

detekt {
    buildUponDefaultConfig = true
}
