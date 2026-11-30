plugins {
    alias(libs.plugins.kotlin)
    alias(libs.plugins.ktor)
    alias(libs.plugins.kotlinter)
    alias(libs.plugins.detekt)
    alias(libs.plugins.serialization)
    jacoco
}

group = "net.chrissearle"
version = "0.0.1"

application {
    mainClass.set("net.chrissearle.alpacamet.ApplicationKt")
    applicationName = "alpaca-met-no"
}

base {
    archivesName = "alpaca-met-no"
}

kotlin {
    jvmToolchain(25)
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.bundles.ktor.server)
    implementation(libs.bundles.ktor.client)
    implementation(libs.ktor.network)
    implementation(libs.bundles.serialization)
    implementation(libs.arrow.core)
    implementation(libs.kotlin.logging)

    runtimeOnly(libs.bundles.logging)

    testImplementation(libs.bundles.test)
}

tasks.check {
    dependsOn(tasks.detektMain, tasks.detektTest)
}

listOf("distTar", "distZip", "shadowJar", "startShadowScripts", "shadowDistTar", "shadowDistZip").forEach { name ->
    tasks.named(name) { enabled = false }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

jacoco {
    toolVersion = libs.versions.jacoco.get()
}

tasks.test {
    finalizedBy(tasks.jacocoTestReport)
}

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    reports {
        xml.required = true
        html.required = true
    }
}
