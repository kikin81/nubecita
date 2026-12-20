package net.kikin.nubecita.feature.profile.impl.ui

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.data.models.LiveStatusUiFixtures
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.FixtureFocus
import net.kikin.nubecita.designsystem.component.LocalFocusShownInFixture
import net.kikin.nubecita.feature.profile.impl.ProfileHeaderUi
import kotlin.time.Instant

/**
 * The profile avatar of someone who is live: the burst, its seat on the banner,
 * and the LIVE pill in the three languages the app ships, plus the pill at a
 * large font size, where it grows upward over the picture and not into the name.
 *
 * The banner here is the image placeholder. The seat over a red and over a pale
 * banner is pinned in `:designsystem`'s `LiveAvatarScreenshotTest`, which can
 * draw those colours without an image loader. The fixture status ends in 2099,
 * so the mark does not depend on the day the baseline was made.
 */
private val LIVE_HEADER =
    ProfileHeaderUi(
        did = "did:plc:marisol",
        handle = "marisol.dev",
        displayName = "Marisol Vega",
        avatarUrl = null,
        bannerUrl = null,
        bio = "Compose, shapes and motion. Streaming most evenings.",
        location = null,
        website = null,
        joinedAt = Instant.parse("2023-04-15T12:00:00Z"),
        postsCount = 412,
        followersCount = 2_142,
        followsCount = 342,
        liveStatus = LiveStatusUiFixtures.live(),
    )

@Composable
private fun HeroFixture(header: ProfileHeaderUi) {
    NubecitaTheme(dynamicColor = false) {
        Surface {
            ProfileHero(
                header = header,
                headerError = null,
                showSupporterBadge = false,
                onRetryHeader = {},
                onVerificationBadgeClick = {},
                onLiveAvatarClick = {},
            )
        }
    }
}

@PreviewTest
@Preview(name = "hero-live-light", showBackground = true)
@Preview(name = "hero-live-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "hero-live-es419", showBackground = true, locale = "b+es+419")
@Preview(name = "hero-live-ptBR", showBackground = true, locale = "pt-rBR")
@Preview(name = "hero-live-es419-large-font", showBackground = true, locale = "b+es+419", fontScale = 1.5f)
@Composable
private fun ProfileHeroLiveScreenshot() {
    HeroFixture(LIVE_HEADER)
}

/** The same person once the stream is over: today's ring, no mark, no pill. */
@PreviewTest
@Preview(name = "hero-live-ended-light", showBackground = true)
@Preview(name = "hero-live-ended-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfileHeroLiveEndedScreenshot() {
    HeroFixture(LIVE_HEADER.copy(liveStatus = LiveStatusUiFixtures.live(expiresAt = Instant.parse("2020-01-01T00:00:00Z"))))
}

/** The live avatar holding keyboard focus: the ring sits outside the mark and clear of the name. */
@PreviewTest
@Preview(name = "hero-live-focused-light", showBackground = true)
@Preview(name = "hero-live-focused-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ProfileHeroLiveFocusedScreenshot() {
    CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.Avatar) {
        HeroFixture(LIVE_HEADER)
    }
}
