plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.oakstack.mvvmkit"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.oakstack.mvvmkit"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // 10.0.2.2 is the computer as the emulator sees it. Another server: ./gradlew ... -PapiUrl=https://api.example.com/
        val apiUrl = providers.gradleProperty("apiUrl").getOrElse("http://10.0.2.2:10240/")
        buildConfigField("String", "API_URL", "\"$apiUrl\"")
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":data"))
    implementation(project(":domain"))
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.compose.material3)
    implementation(libs.coroutines.android)
    implementation(libs.hilt.android)
    implementation(libs.hilt.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.serialization.json)
    ksp(libs.hilt.compiler)
    annotationProcessor(libs.kotlin.metadata) // Hilt 2.61 brings one that cannot read Kotlin 2.5 yet

    debugImplementation(libs.compose.test.manifest)
    testImplementation(project(":server"))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.hilt.testing)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    kspTest(libs.hilt.compiler)
    testAnnotationProcessor(libs.kotlin.metadata)
}
