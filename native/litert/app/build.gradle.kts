plugins { id("com.android.application") }
android {
    namespace = "org.saha.ai"
    compileSdk = 36
    defaultConfig {
        applicationId = "org.saha.ai.literttrial"
        minSdk = 28
        targetSdk = 35
        versionCode = 8
        versionName = "0.7.0-dev-litert-trial"
        manifestPlaceholders["sahaAppLabel"] = "Saha AI"
        testInstrumentationRunner = "org.saha.ai.SahaSmokeRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets {
        getByName("main") {
            manifest.srcFile("../../../app/src/main/AndroidManifest.xml")
            java.srcDir("../../../app/src/main/java")
            res.srcDir("../../../app/src/main/res")
        }
        getByName("androidTest") { java.srcDir("../../../app/src/androidTest/java") }
    }
}
dependencies { implementation(project(":bridge")) }
