plugins {
    alias(libs.plugins.nubecita.android.library.compose)
}

android {
    namespace = "net.kikin.nubecita.designsystem"

    lint {
        lintConfig = file("lint.xml")
    }
}

dependencies {
    implementation(platform(libs.coil.bom))
    implementation(project(":core:common"))
    implementation(project(":data:models"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material3.adaptive.navigation)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material3.adaptive.navigation3)
    implementation(libs.androidx.compose.ui.text.google.fonts)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.palette)
    // SpatialSessionEnvironment + SpatialScaffold. Keep XR out of :core:common, which
    // the Wear app depends on.
    implementation(libs.androidx.xr.compose)
    implementation(libs.atproto.compose)
    implementation(libs.atproto.compose.material3)
    implementation(libs.coil.compose)

    testImplementation(libs.junit.jupiter.params)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
