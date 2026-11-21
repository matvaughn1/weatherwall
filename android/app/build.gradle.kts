plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The photo library is shared with the desktop wallpaper: copy it into the
// APK's assets at build time instead of keeping a second copy in git.
val photoAssets = layout.buildDirectory.dir("generated/photoAssets").get().asFile
val copyPhotos by tasks.registering(Sync::class) {
    from("../../package/contents/photos") { into("photos") }
    from("../../package/contents/ui/images") { into("images"); include("*.png") }
    into(photoAssets)
}

android {
    namespace = "com.matvaughn.weatherwall"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.matvaughn.weatherwall"
        minSdk = 26
        targetSdk = 36
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "1.2.0"
    }

    sourceSets["main"].assets.srcDir(photoAssets)

    // Optional release signing from the environment (CI); otherwise debug-signed.
    val ks = System.getenv("ANDROID_KEYSTORE")
    if (ks != null) {
        signingConfigs.create("release") {
            storeFile = file(ks)
            storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_KEY_ALIAS")
            keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (ks != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources {
        // photos and maps are already compressed; keep shaders readable as-is too
        noCompress += listOf("jpg", "png", "frag")
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

tasks.named("preBuild") { dependsOn(copyPhotos) }

dependencies {
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.appcompat:appcompat:1.7.1")
}
