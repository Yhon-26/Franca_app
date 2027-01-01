import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val baseVersion = "0.3.10"
val deliveryBuildId = providers.gradleProperty("franca.buildId").orNull
val releaseCheck = providers.gradleProperty("franca.releaseCheck").orNull == "true"
val freshInstall = providers.gradleProperty("franca.freshInstall").orNull == "true"
require(!(releaseCheck && freshInstall)) { "Choose one isolated release package" }
require(deliveryBuildId == null || deliveryBuildId.matches(Regex("[a-f0-9]{12}"))) {
    "franca.buildId must have 12 lowercase hexadecimal characters"
}

android {
    namespace = "com.grafito.finanzas"
    compileSdk = 37
    ndkVersion = "27.1.12297006"
    defaultConfig {
        applicationId = "com.grafito.finanzas"
        minSdk = 26
        targetSdk = 37
        versionCode = 82
        versionName = baseVersion
        manifestPlaceholders["francaBuildId"] = deliveryBuildId ?: "local"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["francaAppLabel"] = "@string/app_name"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            if (!releaseCheck && !freshInstall) applicationIdSuffix = ".play"
            if (releaseCheck) applicationIdSuffix = ".releasecheck"
            if (freshInstall) {
                applicationIdSuffix = ".personal"
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        create("validation") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".validation"
            matchingFallbacks += listOf("debug")
        }
    }
    testBuildType = "validation"
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets.named("androidTest") {
        assets.directories += "$projectDir/schemas"
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    // Keep transitive dependencies current without including Play Services Auth in release.
    constraints {
        implementation("androidx.fragment:fragment:1.9.2")
        implementation("androidx.loader:loader:1.2.0")
        implementation("com.google.android.gms:play-services-basement:18.12.1")
    }
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    implementation("net.zetetic:sqlcipher-android:4.22.0")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.graphics:graphics-path:1.1.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    add("validationImplementation", "com.google.android.gms:play-services-auth:22.0.0")
    implementation("androidx.work:work-runtime:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    add("validationImplementation", "org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    // Tests resolve independently; give them a copy of the same platform constraints.
    androidTestImplementation(composeBom.copy())
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.7.0")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// Audit only the runtime artifacts shipped to Play. Never update the baseline implicitly.
tasks.register("inventoryPlayRuntime") {
    val playRuntime = configurations.named("releaseRuntimeClasspath")
    val artifacts = playRuntime.get().incoming.artifacts.resolvedArtifacts
    val report = layout.buildDirectory.file("reports/play-runtime.sha256")
    inputs.files(playRuntime)
    outputs.file(report)
    doLast {
        val sha = MessageDigest.getInstance("SHA-256")
        val rows = artifacts.get().map { item ->
            val hash = sha.digest(item.file.readBytes()).joinToString("") { "%02x".format(it) }
            "$hash  ${item.id.componentIdentifier.displayName}  ${item.file.name}"
        }.distinct().sorted()
        report.get().asFile.apply { parentFile.mkdirs(); writeText(rows.joinToString("\n", postfix = "\n")) }
    }
}
