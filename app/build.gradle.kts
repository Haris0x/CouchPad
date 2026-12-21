plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.protobuf)
    alias(libs.plugins.roborazzi)
}

val testAdMobAppId = "ca-app-pub-3940256099942544~3347511713"
val testAdMobBannerId = "ca-app-pub-3940256099942544/9214589741"
// Real IDs are used for release builds only: debug builds always get Google's test ads, so developing
// and testing never generates invalid traffic on the real ad unit.
val isReleaseBuild = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }
val admobAppId = if (isReleaseBuild) providers.gradleProperty("admobAppId").getOrElse(testAdMobAppId) else testAdMobAppId
val admobBannerId = if (isReleaseBuild) providers.gradleProperty("admobBannerId").getOrElse(testAdMobBannerId) else testAdMobBannerId

android {
    namespace = "com.projectp.tvremote"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.a101apps.couchpadremote"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.0"
    }

    // Two distributions of the same app:
    //  - play:   Google Play build. Shows an AdMob banner; a yearly subscription removes ads and unlocks
    //            editing of the shortcut strip.
    //  - github: ad-free build for GitHub releases. No ad or billing code, everything unlocked.
    flavorDimensions += "dist"
    productFlavors {
        create("play") {
            dimension = "dist"
            // Test IDs by default. Real IDs are passed with -PadmobAppId=... -PadmobBannerId=... (or put in
            // ~/.gradle/gradle.properties); play release builds refuse to run with the test IDs.
            manifestPlaceholders["admobAppId"] = admobAppId
            buildConfigField("String", "ADMOB_BANNER_ID", "\"$admobBannerId\"")
            buildConfigField("String", "PREMIUM_PRODUCT_ID", "\"couchpad_premium_yearly\"")
        }
        create("github") {
            dimension = "dist"
        }
    }

    // Upload key for release builds. Location and passwords come from ~/.gradle/gradle.properties
    // (uploadStoreFile, uploadStorePassword, uploadKeyAlias, uploadKeyPassword), never from the repo.
    // Without them a release build is simply left unsigned.
    val uploadStoreFile = providers.gradleProperty("uploadStoreFile").orNull
    signingConfigs {
        if (uploadStoreFile != null) {
            create("upload") {
                storeFile = file(uploadStoreFile)
                storePassword = providers.gradleProperty("uploadStorePassword").get()
                keyAlias = providers.gradleProperty("uploadKeyAlias").get()
                keyPassword = providers.gradleProperty("uploadKeyPassword").get()
            }
        }
    }

    buildTypes {
        release {
            if (uploadStoreFile != null) signingConfig = signingConfigs.getByName("upload")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            )
        }
    }
}

protobuf {
    protoc {
        artifact = libs.protobuf.protoc.get().toString()
    }
    generateProtoTasks {
        all().forEach { task ->
            task.builtins {
                create("java") { option("lite") }
                create("kotlin") { option("lite") }
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.protobuf.kotlin.lite)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.bouncycastle.bcpkix)
    implementation(libs.androidx.glance.appwidget)

    // Play build only: ads, consent (GDPR) and billing.
    "playImplementation"(libs.play.services.ads)
    "playImplementation"(libs.play.ump)
    "playImplementation"(libs.play.billing)
    // The ads SDK drags in a very old androidx.fragment (1.1.0), which Play flags as an outdated SDK.
    "playImplementation"(libs.androidx.fragment)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Screenshot tests (JVM rendering via Robolectric + Roborazzi); see the `screenshots` test package.
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Screenshot tests are slow (Robolectric native graphics) and only useful when recording, so they
// run only when asked for: via a *Roborazzi task (e.g. recordRoborazziDebug) or -Pscreenshots.
val runScreenshots = providers.gradleProperty("screenshots").isPresent ||
    gradle.startParameter.taskNames.any { it.contains("Roborazzi", ignoreCase = true) }

tasks.withType<Test>().configureEach {
    if (!runScreenshots) exclude("com/projectp/tvremote/screenshots/**")
}

roborazzi {
    outputDir.set(rootProject.layout.projectDirectory.dir("screenshots"))
}

// A Play release must not ship with Google's sample ad IDs.
tasks.matching { it.name == "bundlePlayRelease" || it.name == "assemblePlayRelease" }.configureEach {
    doFirst {
        check(admobAppId != testAdMobAppId && admobBannerId != testAdMobBannerId) {
            "Set real AdMob IDs with -PadmobAppId=... -PadmobBannerId=... before building a Play release."
        }
    }
}
