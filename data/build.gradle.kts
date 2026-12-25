plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

android {
    namespace = "com.oakstack.mvvmkit.data"
    compileSdk = 36
    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

room3 { schemaDirectory("$projectDir/schemas") }

// "implementation" everywhere: the app sees the interfaces of :domain, but neither Room nor Retrofit.
dependencies {
    implementation(project(":domain"))
    implementation(libs.coroutines.android)
    implementation(libs.datastore)
    implementation(libs.hilt.android)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.serialization)
    implementation(libs.room.runtime)
    implementation(libs.serialization.json)
    implementation(libs.sqlite.framework)
    ksp(libs.hilt.compiler)
    ksp(libs.room.compiler)

    testImplementation(project(":server"))
    testImplementation(libs.coroutines.test)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlin.test)
}
