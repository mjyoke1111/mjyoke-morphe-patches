plugins {
    alias(libs.plugins.android.library)
}

android {
    // Deliberately does not use app.morphe.extension.shared: that namespace belongs to the X
    // shared library module. Only the Gradle namespace / R class differs; the Java packages
    // inside stay app.morphe.extension.shared.* so patch descriptors still resolve.
    namespace = "app.morphe.extension.gphotos.library"

    compileSdk = 36

    defaultConfig {
        minSdk = 23
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    compileOnly(libs.annotation)
    testImplementation("junit:junit:4.13.2")
}
