plugins {
    alias(libs.plugins.nubecita.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "net.kikin.nubecita.feature.livenow.api"
}

dependencies {
    // GuestAccessible is a supertype of the route.
    api(project(":core:common"))
    // AuthorUi / LiveStatusUi in LiveNow.from, VerifiedBadge as a field.
    api(project(":data:models"))
    api(libs.androidx.navigation3.runtime)
    api(libs.kotlinx.serialization.json)
}
