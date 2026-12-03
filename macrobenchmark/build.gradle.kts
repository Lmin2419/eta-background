plugins { id("com.android.test") }

android {
    namespace = "io.github.mangi.eta.measure"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    targetProjectPath = ":app"
    defaultConfig {
        minSdk = 33
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    experimentalProperties["android.experimental.self-instrumenting"] = true
}

androidComponents.beforeVariants { it.enable = it.buildType == "benchmark" }

dependencies {
    implementation("androidx.benchmark:benchmark-macro-junit4:1.4.1")
    implementation("androidx.test.ext:junit:1.3.0")
    implementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
