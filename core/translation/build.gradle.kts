plugins {
    alias(libs.plugins.nubecita.android.library)
    alias(libs.plugins.nubecita.android.hilt)
    alias(libs.plugins.nubecita.android.flavors)
}

android {
    namespace = "net.kikin.nubecita.core.translation"

    // The `environment` flavor dimension splits the DI bindings. `production`
    // binds the ML Kit engine and its language packs. `bench` wraps them: in
    // the marketing scenario (the Play Store captures) a foreign-language
    // post is "translated" from a table generated with the fixtures, so the
    // captures need no language pack and no network; in every other bench
    // scenario the wrappers pass straight through to ML Kit. The dimension
    // and its flavors come from the `nubecita.android.flavors` plugin.
}

dependencies {
    api(project(":data:models"))

    implementation(project(":core:common"))
    implementation(project(":core:preferences"))
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.atproto.models)
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.mlkit.language.id)
    implementation(libs.mlkit.translate)
    implementation(libs.timber)

    // BenchFixtureSet: which fixture set this launch shows.
    benchImplementation(project(":core:auth"))
    benchImplementation(libs.kotlinx.serialization.json)

    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
}
