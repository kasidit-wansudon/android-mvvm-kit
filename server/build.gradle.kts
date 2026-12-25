plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application { mainClass = "com.oakstack.mvvmkit.server.MainKt" }

dependencies {
    implementation(libs.serialization.json)
    testImplementation(libs.kotlin.test)
}
