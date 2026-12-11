plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(project(":crypto-api"))
    implementation(libs.joda.time)
    implementation(libs.commons.io)
    implementation(libs.commons.codec)
    implementation(libs.kxml2)

    testImplementation(project(":crypto-spike"))
    testRuntimeOnly(project(":crypto-bc"))
    testImplementation(kotlin("test-junit5"))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

sourceSets {
    test {
        resources.srcDir(rootProject.file("fixtures/kdbx"))
    }
}

tasks.test {
    useJUnitPlatform()
    testLogging {
        events("passed", "skipped", "failed")
    }
}
