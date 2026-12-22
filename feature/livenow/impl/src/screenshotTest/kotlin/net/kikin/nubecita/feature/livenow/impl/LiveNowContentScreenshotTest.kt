package net.kikin.nubecita.feature.livenow.impl

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.data.models.VerifiedBadge
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.FixtureFocus
import net.kikin.nubecita.designsystem.component.LocalFocusShownInFixture

private val STATE =
    LiveNowState(
        displayName = "Marisol Vega",
        handle = "marisol.dev",
        did = "did:plc:marisol",
        avatarUrl = null,
        verifiedBadge = VerifiedBadge.Verified,
        title = "Shape morphing in Compose, from scratch",
        domain = "stream.place",
        link = "https://stream.place/marisol.dev",
        // No image loader in the screenshot host: every fixture shows the block
        // a stream without a preview gets.
        thumbUrl = null,
        canReport = true,
    )

/**
 * The card's body on the surface the scene gives it: the sheet's container
 * colour, with the top room a drag handle or the dialog card provides. No
 * `fillMaxSize`, so each baseline is as tall as the card.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardFixture(
    state: LiveNowState,
    modifier: Modifier = Modifier,
) {
    NubecitaTheme(dynamicColor = false) {
        Surface(color = BottomSheetDefaults.ContainerColor, modifier = modifier) {
            LiveNowContent(
                state = state,
                onWatch = {},
                onOpenProfile = {},
                onReport = {},
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

@PreviewTest
@Preview(name = "card-light", widthDp = 412)
@Preview(name = "card-dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "card-es419", widthDp = 412, locale = "b+es+419")
@Preview(name = "card-ptBR", widthDp = 412, locale = "pt-rBR")
@Composable
private fun LiveNowCardScreenshot() {
    CardFixture(STATE)
}

/** The widest the card is drawn: the 560dp dialog card on a tablet. */
@PreviewTest
@Preview(name = "card-dialog-width-light", widthDp = 560)
@Composable
private fun LiveNowCardDialogWidthScreenshot() {
    CardFixture(STATE)
}

/** A status with no CID can't be reported, so the card has no Report. */
@PreviewTest
@Preview(name = "card-no-report-light", widthDp = 412)
@Composable
private fun LiveNowCardNoReportScreenshot() {
    CardFixture(STATE.copy(canReport = false, verifiedBadge = VerifiedBadge.None))
}

/** "Watch now" found nothing to open the stream with. */
@PreviewTest
@Preview(name = "card-watch-failed-light", widthDp = 412)
@Preview(name = "card-watch-failed-dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LiveNowCardWatchFailedScreenshot() {
    CardFixture(STATE.copy(watchFailed = true))
}

/**
 * Text at 1.3x, where "Open profile" moves under the author and takes the full
 * width: beside the name it would leave too little of it at larger sizes. The
 * whole card, so the stacked button is in the picture.
 */
@PreviewTest
@Preview(name = "card-large-text-profile-button-below", widthDp = 360, fontScale = 1.3f)
@Composable
private fun LiveNowCardLargeTextScreenshot() {
    CardFixture(STATE)
}

/**
 * A long title and long names at 2x font size on a small phone, inside the
 * scrolling column the scene wraps the card in: nothing is clipped at the top,
 * the title stops at three lines, and the rest is reached by scrolling.
 */
@PreviewTest
@Preview(name = "card-long-title-2x-small-phone", widthDp = 360, heightDp = 520, fontScale = 2f, locale = "b+es+419")
@Composable
private fun LiveNowCardLongTitleLargeFontScreenshot() {
    Box(modifier = Modifier.width(360.dp).height(520.dp)) {
        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            CardFixture(
                STATE.copy(
                    title =
                        "Construyendo un cliente de Bluesky nativo desde cero: formas, movimiento, " +
                            "navegación adaptable y todo lo que salió mal por el camino, en directo y sin guion",
                    displayName = "Marisol Vega de la Fuente y Montenegro",
                    handle = "marisol-vega-de-la-fuente.example.social",
                    domain = "a-very-long-subdomain.stream.place",
                ),
            )
        }
    }
}

/**
 * The Watch now and Open profile buttons' keyboard focus rings (T-Drawable_Focus). Forced
 * through [LocalFocusShownInFixture]: the screenshot host renders one frame with no focus owner.
 */
@PreviewTest
@Preview(name = "card-focus-watch-light", widthDp = 412)
@Preview(name = "card-focus-watch-dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LiveNowCardFocusWatchScreenshot() {
    CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.LiveNowWatch) {
        CardFixture(STATE)
    }
}

@PreviewTest
@Preview(name = "card-focus-open-profile-light", widthDp = 412)
@Preview(name = "card-focus-open-profile-dark", widthDp = 412, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LiveNowCardFocusOpenProfileScreenshot() {
    CompositionLocalProvider(LocalFocusShownInFixture provides FixtureFocus.LiveNowOpenProfile) {
        CardFixture(STATE)
    }
}
