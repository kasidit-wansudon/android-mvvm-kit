// No Android in here. Whatever this module says about the app can be tested without a device.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(libs.coroutines.core)
    implementation(libs.inject)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.kotlin.test)
}
