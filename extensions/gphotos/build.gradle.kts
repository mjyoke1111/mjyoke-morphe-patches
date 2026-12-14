extension {
    // Must not be shared.mpe: the X (Twitter) extension owns that name in this bundle.
    name = "extensions/gphotos.mpe"
}

android {
    // Unique per extension to avoid install-time package collisions. The Java packages stay
    // under app.morphe.extension.* so patch descriptors keep resolving.
    namespace = "app.morphe.extension.gphotos"

    compileSdk = 36

    defaultConfig {
        // Oldest Google Photos release supported by the ported patch set.
        minSdk = 23
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":extensions:gphotos:library"))
}
