plugins {
    alias(libs.plugins.nubecita.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "net.kikin.nubecita.feature.mediaviewer.api"
}

dependencies {
    api(project(":core:common"))
    api(libs.androidx.navigation3.runtime)
    api(libs.kotlinx.serialization.json)
}
