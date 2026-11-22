plugins { id("com.android.application"); id("org.jetbrains.kotlin.plugin.compose") }
val releaseStore = providers.environmentVariable("VTM_RELEASE_STORE_FILE").orNull
val releaseAlias = providers.environmentVariable("VTM_RELEASE_KEY_ALIAS").orNull
val releaseStorePassword = providers.environmentVariable("VTM_RELEASE_STORE_PASSWORD").orNull
val releaseKeyPassword = providers.environmentVariable("VTM_RELEASE_KEY_PASSWORD").orNull
val validateReleaseSigning = tasks.register("validateReleaseSigningCredentials") {
    doLast {
        check(!releaseStore.isNullOrBlank() && file(releaseStore).isFile &&
            !releaseAlias.isNullOrBlank() && !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank()) {
            "Release requires VTM_RELEASE_STORE_FILE, VTM_RELEASE_KEY_ALIAS, VTM_RELEASE_STORE_PASSWORD and VTM_RELEASE_KEY_PASSWORD."
        }
    }
}
tasks.configureEach {
    if (name == "preReleaseBuild") dependsOn(validateReleaseSigning)
}
android {
    namespace = "io.vtm.tile"
    compileSdk = 36
    signingConfigs {
        create("release") {
            if (!releaseStore.isNullOrBlank()) storeFile = file(releaseStore)
            storePassword = releaseStorePassword
            keyAlias = releaseAlias
            keyPassword = releaseKeyPassword
        }
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
        }
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
    defaultConfig {
        applicationId = "io.vtm.tile"; minSdk = 28; targetSdk = 36; versionCode = 36; versionName = "0.14.0"
        ndk { abiFilters += listOf("arm64-v8a") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    packaging { jniLibs { excludes += listOf("**/libvtmclient.so","**/libvtm_tile_exec.so","**/libtermux.so","**/libssh_exec.so","**/libvtm_launcher.so"); useLegacyPackaging = true; keepDebugSymbols += listOf("**/libvtm_directvt.so") } }
    sourceSets.getByName("main").assets.srcDir("build/generated/localAssets")
    sourceSets.getByName("main").assets.srcDir("../licenses")
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}
tasks.withType<Test>().configureEach {
    systemProperty("vtm.nativeMenuReportDir", layout.buildDirectory.dir("reports/native-menu/$name").get().asFile.absolutePath)
}
dependencies {
    implementation(project(":terminal-view"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.json:json:20240303")
    testImplementation("org.apache.sshd:sshd-core:2.16.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.08.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation(platform("androidx.compose:compose-bom:2025.08.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("com.github.mwiede:jsch:2.28.8")
    implementation("org.bouncycastle:bcprov-jdk18on:1.86")
}
