package net.kikin.nubecita.feature.onboarding.impl.welcome

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.designsystem.preview.PreviewNubecitaScreenPreviews

/**
 * One baseline set per step of the new-account welcome, across the Phone /
 * Foldable / Tablet × Light / Dark matrix. Avatars are null, so rows render
 * the hue fallback and the baselines need no network images.
 */

private val accounts =
    persistentListOf(
        WelcomeAccountUi("did:plc:a", "alice.bsky.social", "Alice", null, "Painter and printmaker."),
        WelcomeAccountUi("did:plc:b", "bob.bsky.social", null, null, null),
        WelcomeAccountUi("did:plc:c", "carol.bsky.social", "Carol", null, "Writes about science and the sea."),
    )

private val feeds =
    persistentListOf(
        WelcomeFeedUi("at://did:plc:f/app.bsky.feed.generator/art", "Art", "artfeed.bsky.social", null, "New art from people you might like."),
        WelcomeFeedUi("at://did:plc:f/app.bsky.feed.generator/sci", "Science", "sci.bsky.social", null, null),
    )

@Composable
private fun Fixture(state: NewAccountWelcomeState) {
    NubecitaCanvasPreviewTheme { NewAccountWelcomeContent(state = state, onEvent = {}) }
}

@PreviewTest
@PreviewNubecitaScreenPreviews
@Composable
private fun NewAccountWelcomeIntroPreviews() {
    Fixture(NewAccountWelcomeState(handle = "newbie.bsky.social", displayName = "Newbie"))
}

@PreviewTest
@PreviewNubecitaScreenPreviews
@Composable
private fun NewAccountWelcomeInterestsPreviews() {
    Fixture(NewAccountWelcomeState(step = WelcomeStep.Interests, selectedTags = persistentSetOf("art", "science")))
}

@PreviewTest
@PreviewNubecitaScreenPreviews
@Composable
private fun NewAccountWelcomeFollowPreviews() {
    Fixture(
        NewAccountWelcomeState(
            step = WelcomeStep.Follow,
            accounts = accounts,
            selectedAccountDids = persistentSetOf("did:plc:a", "did:plc:c"),
        ),
    )
}

@PreviewTest
@PreviewNubecitaScreenPreviews
@Composable
private fun NewAccountWelcomeFeedsPreviews() {
    Fixture(
        NewAccountWelcomeState(
            step = WelcomeStep.Feeds,
            feeds = feeds,
            pinnedFeedUris = persistentSetOf(feeds.first().uri),
        ),
    )
}
