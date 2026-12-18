plugins {
    id("com.android.test")
    alias(libs.plugins.kotlin.android)
}
android {
    namespace = "com.pasarguard.benchmark"
    compileSdk = 35
    targetProjectPath = ":app"
    defaultConfig {
        minSdk = 28
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    experimentalProperties["android.experimental.self-instrumenting"] = true
}
androidComponents {
    beforeVariants { it.enable = it.buildType == "benchmark" }
}
dependencies {
    implementation("androidx.test.ext:junit:1.2.1")
    implementation("androidx.test:runner:1.6.2")
    implementation("androidx.benchmark:benchmark-macro-junit4:1.3.4")
}
