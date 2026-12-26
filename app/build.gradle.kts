import java.util.Properties
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("jacoco")
}

// Tek surum kaynagi: proje kokundeki VERSION.txt (ornek: 1.0.0)
val appVersionName: String = rootProject.file("VERSION.txt").readText().trim().ifEmpty { "1.0.0" }
val appVersionCode: Int = run {
    val parts = appVersionName.split('.').map { it.toLongOrNull() }
    require(parts.size == 3 && parts.all { it != null && it >= 0L }) {
        "VERSION.txt gecersiz: '$appVersionName' (beklenen: 1.0.0)"
    }
    val (major, minor, patch) = parts.filterNotNull()
    require(major in 0L..2100L && minor < 1000L && patch < 1000L) {
        "VERSION.txt icinde major 0..2100, minor ve patch 0..999 araliginda olmali"
    }
    val code = major * 1_000_000L + minor * 1_000L + patch
    require(code in 1L..2_100_000_000L) { "VERSION.txt versionCode sinirini asiyor" }
    code.toInt()
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun localProp(name: String) = localProps.getProperty(name)?.trim().orEmpty()
val releaseStore = localProp("RELEASE_STORE_FILE")
val hasReleaseKey = releaseStore.isNotEmpty() &&
    localProp("RELEASE_STORE_PASSWORD").isNotEmpty() &&
    localProp("RELEASE_KEY_ALIAS").isNotEmpty() &&
    localProp("RELEASE_KEY_PASSWORD").isNotEmpty() &&
    rootProject.file(releaseStore).isFile

android {
    namespace = "com.makay.save"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.makay.save"
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        buildConfigField("String", "UPDATE_GITHUB_OWNER", "\"makaydestek\"")
        buildConfigField("String", "UPDATE_GITHUB_REPO", "\"Makay-Save\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = rootProject.file(releaseStore)
                storePassword = localProp("RELEASE_STORE_PASSWORD")
                keyAlias = localProp("RELEASE_KEY_ALIAS")
                keyPassword = localProp("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Debug imza fallback YOK; keystore yoksa asagidaki guard assembleRelease'i kirar.
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
        // Mevcut uyarılar baseline'da kabul edilir; YENİ uyarılar derlemeyi kırar (kapı).
        baseline = file("lint-baseline.xml")
        warningsAsErrors = true
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/LICENSE*",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/*.kotlin_module",
                "**/kotlin-tooling-metadata.json"
            )
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }

    splits {
        abi {
            isEnable = false
        }
    }
}

// Teslimat yalnizca APK/ klasoru: MakaySave_vX.Y.Z.apk + ayni adli .sha256 + mapping
fun deleteDeliveryArtifactsIn(dir: java.io.File) {
    if (!dir.exists()) return
    dir.walkTopDown().forEach { f ->
        if (!f.isFile) return@forEach
        val n = f.name.lowercase()
        if (n.endsWith(".apk") || n.endsWith(".apk.sha256") || n.endsWith(".aab")) {
            f.delete()
        }
    }
}

fun deleteStrayDeliveryApks(keepDir: java.io.File) {
    val root = rootProject.layout.projectDirectory.asFile
    deleteDeliveryArtifactsIn(layout.buildDirectory.dir("outputs/apk").get().asFile)
    deleteDeliveryArtifactsIn(layout.buildDirectory.dir("outputs/bundle").get().asFile)
    deleteDeliveryArtifactsIn(root.resolve("app/release"))
    deleteDeliveryArtifactsIn(root.resolve("release"))
    root.listFiles()?.forEach { f ->
        if (!f.isFile) return@forEach
        val n = f.name.lowercase()
        if (n.endsWith(".apk") || n.endsWith(".apk.sha256") || n.endsWith(".aab")) {
            f.delete()
        }
    }
    check(keepDir.exists())
}

tasks.register("publishReleaseApk") {
    group = "distribution"
    description = "Release APK + SHA-256 + R8 mapping'i yalnizca APK/ klasorune yazar"
    doFirst {
        check(hasReleaseKey) {
            "publishReleaseApk: uretim keystore zorunlu (debug imzali yayin engellendi)."
        }
    }
    doLast {
        val src = layout.buildDirectory.file("outputs/apk/release/app-release.apk").get().asFile
        check(src.exists()) { "APK bulunamadi: ${src.absolutePath}" }
        val apkDir = rootProject.layout.projectDirectory.dir("APK").asFile
        apkDir.mkdirs()
        val ver = rootProject.file("VERSION.txt").readText().trim()
        val named = apkDir.resolve("MakaySave_v$ver.apk")
        val shaFile = apkDir.resolve("MakaySave_v$ver.apk.sha256")
        val staging = apkDir.resolve(".staging-app-release.apk")

        src.copyTo(staging, overwrite = true)
        apkDir.listFiles()?.forEach { f ->
            if (f.isFile && f.name != staging.name) f.delete()
        }
        staging.copyTo(named, overwrite = true)
        staging.delete()

        val mappingSrc = layout.buildDirectory.file("outputs/mapping/release/mapping.txt").get().asFile
        val mappingOut = apkDir.resolve("MakaySave_v$ver-mapping.txt")
        if (mappingSrc.exists()) {
            mappingSrc.copyTo(mappingOut, overwrite = true)
        } else {
            mappingOut.delete()
        }

        val ps = listOf(
            "powershell", "-NoProfile", "-Command",
            "\$h=(Get-FileHash -Algorithm SHA256 -Path '${named.absolutePath.replace("'", "''")}').Hash.ToLower(); " +
                "Set-Content -Path '${shaFile.absolutePath.replace("'", "''")}' -Value (\$h + '  MakaySave_v$ver.apk') -Encoding ascii; " +
                "Write-Output \$h"
        )
        val proc = ProcessBuilder(ps).redirectErrorStream(true).start()
        val hex = proc.inputStream.bufferedReader().readText().trim()
        check(proc.waitFor() == 0 && hex.length == 64) { "SHA-256 olusturulamadi: $hex" }

        deleteStrayDeliveryApks(apkDir)

        check(named.exists()) { "Teslim APK APK/ klasorunde yok: ${named.absolutePath}" }
        println("Published: ${named.absolutePath}")
        println("SHA-256  : ${shaFile.absolutePath}")
        println("Version  : $ver (versionCode=$appVersionCode)")
        println("Fingerprint: $hex")
    }
}

afterEvaluate {
    tasks.named("assembleRelease").configure {
        doFirst {
            check(hasReleaseKey) {
                "assembleRelease: uretim keystore zorunlu. local.properties icinde RELEASE_* alanlarini " +
                    "doldurun; debug imzali release yayini engellendi."
            }
        }
        // publishReleaseApk yalnizca paket gercekten uretildiyse calisir; temizlik/derleme sirasinda
        // APK'nin silinmesine yol acmaz.
        finalizedBy("publishReleaseApk")
    }
    tasks.named("publishReleaseApk").configure {
        onlyIf { file("build/outputs/apk/release/app-release.apk").exists() }
        doFirst {
            // APK yeniden uretilmediyse (up-to-date) yayin adimini atla
            val src = file("build/outputs/apk/release/app-release.apk")
            if (!src.exists()) return@doFirst
        }
    }
    tasks.findByName("packageRelease")?.doFirst {
        check(hasReleaseKey) {
            "packageRelease: uretim keystore zorunlu (debug imza fallback kaldirildi)."
        }
    }
}

// Birim test kapsamı (Jacoco): ./gradlew :app:jacocoTestReport → app/build/reports/jacoco/
tasks.withType<Test>().configureEach {
    configure<JacocoTaskExtension> {
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }
}
tasks.register<JacocoReport>("jacocoTestReport") {
    group = "verification"
    description = "Birim test kapsam raporu (HTML + XML)"
    dependsOn("testDebugUnitTest")
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
    val debugClasses = layout.buildDirectory.dir("tmp/kotlin-classes/debug")
    classDirectories.setFrom(
        files(fileTree(debugClasses) {
            exclude(
                "**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*",
                "**/*\$ComposableSingletons*.*", "**/*\$lambda\$*.*"
            )
        })
    )
    sourceDirectories.setFrom(files("$projectDir/src/main/java"))
    executionData.setFrom(
        files(fileTree(layout.buildDirectory) {
            include("jacoco/testDebugUnitTest.exec")
            include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
        })
    )
}

dependencies {
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.9.2")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.code.gson:gson:2.10.1")

    implementation("androidx.security:security-crypto:1.1.0")
    implementation("androidx.biometric:biometric:1.4.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Ag + medya ayrıştırma + arayüz
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
