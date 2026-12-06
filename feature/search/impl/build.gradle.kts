plugins {
    alias(libs.plugins.nubecita.android.feature)
    // vrba.11: hand-written @Serializable request/response types in the
    // Feeds-tab data layer call XrpcClient.query() directly because the
    // upstream RPC (app.bsky.unspecced.getPopularFeedGenerators) isn't
    // covered by the lex-install pipeline. See
    // github.com/kikin81/atproto-kotlin/issues/108.
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.nubecita.android.flavors)
}

android {
    namespace = "net.kikin.nubecita.feature.search.impl"

    defaultConfig {
        // Hilt-aware runner from :core:testing-android so @HiltAndroidTest
        // tests in src/androidTest/ boot HiltTestApplication and drive the
        // @TestInstallIn-replaced component graph (vrba.9 tap-through tests).
        testInstrumentationRunner = "net.kikin.nubecita.core.testing.android.HiltTestRunner"
    }

    // The `environment` flavor dimension splits the production search
    // repository modules (real `app.bsky.feed.searchPosts` /
    // `app.bsky.unspecced.getPopularFeedGenerators` XRPC calls via
    // `DefaultSearchPostsRepository` / `DefaultSearchFeedsRepository`) from a
    // bench-flavor parallel that binds in-memory `BenchFakeSearchPostsRepository`
    // / `BenchFakeSearchFeedsRepository`. The `:app` module's `bench` flavor
    // consumes the matching variant via the missingDimensionStrategy plumbing
    // in `AndroidLibraryConventionPlugin`; everything that imports
    // `:feature:search:impl` resolves the production variant by default. Mirrors
    // `:feature:feed:impl`'s split (crmi.6 Section A2, `bd show nubecita-xh99`).
    // The `environment` dimension + `production`/`bench` flavors are declared
    // by the `nubecita.android.flavors` convention plugin (applied above).
}

dependencies {
    api(project(":feature:search:api"))

    implementation(project(":core:actors"))
    implementation(project(":core:analytics"))
    implementation(project(":core:auth"))
    implementation(project(":core:common"))
    implementation(project(":core:database"))
    implementation(project(":core:feed-mapping"))
    // PinnedFeedsRepository: seeds isPinned in the Discover tab + pin/unpin write surface.
    implementation(project(":core:feeds"))
    // ModerationPreferencesRepository + applyModeration — drop/cover NSFW results.
    implementation(project(":core:moderation"))
    // FollowRepository: follow/unfollow write surface for the Discover tab.
    implementation(project(":core:post-interactions"))
    implementation(project(":core:post-interactions-ui"))
    implementation(project(":core:post-translation"))
    implementation(project(":core:post-translation-ui"))
    implementation(project(":core:suggestions"))
    // Tap-to-open a feed row pushes FeedView onto the MainShell back stack.
    // The api module ships just the NavKey — :feature:search:impl never
    // depends on :impl, matching the Chats / Profile / Postdetail pattern.
    implementation(project(":feature:feed:api"))
    implementation(project(":feature:mediaviewer:api"))
    // Tap-to-open the post hit pushes a PostDetailRoute onto the MainShell
    // back stack. The api module ships just the NavKey — :feature:search:impl
    // never depends on :impl, matching the Chats / Feed / Profile pattern.
    implementation(project(":feature:postdetail:api"))
    // Tap-to-open an actor row pushes a Profile(handle) onto the MainShell
    // back stack. The api module ships just the NavKey — :feature:search:impl
    // never depends on :impl, matching the Chats / Feed / Postdetail pattern.
    implementation(project(":feature:profile:api"))
    // Tap-to-open a starter pack pushes StarterPack onto the MainShell back stack.
    implementation(project(":feature:starterpack:api"))
    // Custom Tabs: tap an inline link in a post body → in-app browser
    // (same Custom Tab path as Feed / PostDetail).
    implementation(libs.androidx.browser)
    implementation(libs.androidx.compose.material3.adaptive.navigation3)
    implementation(libs.atproto.models)
    implementation(libs.atproto.runtime)
    implementation(libs.timber)

    // vrba.9: Compose UI tap-through tests in androidTest/ need the test
    // manifest's empty Activity so createAndroidComposeRule can launch.
    // Matches :feature:feed:impl's setup until a second feature module
    // adopts the same pattern and the dep moves into the convention plugin.
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(project(":core:testing-android"))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.core)
    // Pin espresso-core explicitly — otherwise compose-ui-test-junit4 pulls a
    // stale transitive version whose InputManagerEventInjectionStrategy uses
    // a hidden API removed in Android 16 / API 36 (NoSuchMethodException on
    // InputManager.getInstance during ComposeRule activity launch). Mirrors
    // :feature:feed:impl.
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.androidx.test.ext.junit)

    kspAndroidTest(libs.hilt.android.compiler)
}
