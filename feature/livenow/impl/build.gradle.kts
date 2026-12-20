plugins {
    alias(libs.plugins.nubecita.android.feature)
}

android {
    namespace = "net.kikin.nubecita.feature.livenow.impl"
}

dependencies {
    api(project(":feature:livenow:api"))

    implementation(project(":core:analytics"))
    implementation(project(":data:models"))
    // The card's two ways out: the author's profile and the report sheet.
    implementation(project(":feature:moderation:api"))
    implementation(project(":feature:profile:api"))
    // Custom Tabs for "Watch now" when no app takes the link.
    implementation(libs.androidx.browser)

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
