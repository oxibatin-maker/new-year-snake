import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.10.1")
}

android {
    namespace = "ru.smokingshop.alarm"
    compileSdk = 35
    defaultConfig {
        applicationId = "ru.smokingshop.alarm"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2-connected"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}


val generateBrandLogo by tasks.registering {
    val source = rootProject.file("brand-logo.b64")
    val output = layout.projectDirectory.file("src/main/res/drawable-nodpi/brand_logo.webp")
    inputs.file(source)
    outputs.file(output)
    doLast {
        output.asFile.parentFile.mkdirs()
        output.asFile.writeBytes(Base64.getDecoder().decode(source.readText().trim()))
    }
}

tasks.named("preBuild").configure {
    dependsOn(generateBrandLogo)
}
