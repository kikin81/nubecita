plugins {
    alias(libs.plugins.nubecita.android.library)
    alias(libs.plugins.nubecita.android.hilt)
    alias(libs.plugins.nubecita.android.flavors)
}

android {
    namespace = "net.kikin.nubecita.core.drafts"

    // The `environment` dimension swaps only the wire layer: production binds
    // `XrpcDraftRemote` (the four `app.bsky.draft.*` calls), bench binds an
    // in-memory `BenchFakeDraftRemote`. `DefaultDraftRepository`, the image
    // store and the device identity are the same code in both flavors, so the
    // offline bench build exercises the real save / update / cleanup logic.
}

dependencies {
    api(project(":core:posting"))
    api(project(":data:models"))

    implementation(project(":core:auth"))
    implementation(project(":core:common"))
    implementation(project(":core:image"))
    implementation(libs.atproto.models)
    implementation(libs.atproto.runtime)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.timber)

    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
}
