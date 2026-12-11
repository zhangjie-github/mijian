import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.jetbrains.compose)
    alias(libs.plugins.kotlin.compose)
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
    implementation(project(":core"))
    implementation(project(":vault-kdbx"))
    implementation(project(":platform-desktop"))
    runtimeOnly(project(":crypto-bc"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
}

compose.desktop {
    application {
        mainClass = "com.mijian.keepass.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "MijianKeepass"
            packageVersion = "1.0.0"
            description = "KeePass KDBX password manager"
            vendor = "Mijian"

            windows {
                iconFile.set(project.file("icons/app.ico"))
                menuGroup = "Mijian"
                shortcut = true
                dirChooser = true
                upgradeUuid = "6f1f4c62-5c2b-4f9a-9f4e-2b0d6c0e7a11"
            }
        }
    }
}
