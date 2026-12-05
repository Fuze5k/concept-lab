plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
}

repositories { mavenCentral() }

dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    testImplementation(kotlin("test"))
}

kotlin { jvmToolchain(21) }

tasks.test {
    useJUnitPlatform()
    // fixtures live next to the shipped scenes: ../concepts and ../tests/invalid
    systemProperty("conceptlab.root", rootDir.parentFile.absolutePath)
    testLogging { events("failed"); showStandardStreams = false }
}

tasks.register<JavaExec>("liveSmoke") {
    group = "verification"
    description = "Generates scenes with the real model. Needs ANTHROPIC_API_KEY. Usage: gradle liveSmoke -Ptopic='a;b'"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.conceptlab.core.LiveSmokeKt")
    systemProperty("conceptlab.root", rootDir.parentFile.absolutePath)
    args = (project.findProperty("topic") as String? ?: "how a refrigerator works").split(";")
}
