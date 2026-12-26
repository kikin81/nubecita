plugins {
    alias(libs.plugins.nubecita.android.library)
    alias(libs.plugins.nubecita.android.hilt)
    alias(libs.plugins.nubecita.android.flavors)
}

android {
    namespace = "net.kikin.nubecita.core.moderation"

    // Mirrors :core:feeds — the `environment` split lets a future bench
    // parallel bind a deterministic fake preferences repository.
    // The `environment` dimension + `production`/`bench` flavors are declared
    // by the `nubecita.android.flavors` convention plugin (applied above).
}

dependencies {
    implementation(project(":core:auth"))
    implementation(project(":core:common"))
    // PostAudienceDefaultRepository owns the `postInteractionSettingsPref` entry
    // in the shared `app.bsky.actor.getPreferences` array (same place as the
    // content-filter prefs), so `:core:posting`'s PostAudience is a domain model
    // here — not a consumer relationship. See design decision D5.
    implementation(project(":core:posting"))
    implementation(project(":core:preferences"))
    implementation(libs.atproto.models)
    implementation(libs.atproto.runtime)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.timber)

    testImplementation(project(":core:testing"))
    testImplementation(libs.atproto.runtime)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
}
