package net.kikin.nubecita.feature.composer.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import net.kikin.nubecita.core.common.time.LocalClock
import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.savedDraftFixture
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.designsystem.preview.PreviewNubecitaScreenPreviews
import net.kikin.nubecita.feature.composer.impl.internal.DraftsPage
import net.kikin.nubecita.feature.composer.impl.internal.DraftsPickerContent
import net.kikin.nubecita.feature.composer.impl.state.DraftsLoadStatus
import net.kikin.nubecita.feature.composer.impl.state.DraftsState
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Baselines for the drafts list. The sheet needs a window, so these render
 * [DraftsPickerContent] directly, like the other picker fixtures, and
 * [DraftsPage] for the list as it takes over the composer on a wide window.
 *
 * The clock is pinned to noon UTC so the "saved … ago" text doesn't drift.
 */
private val FixtureClock =
    object : Clock {
        override fun now(): Instant = Instant.parse("2026-11-29T12:00:00Z")
    }

// One row of every kind the list has to tell apart: plain text with a link,
// a thread with a quote, this device's images, images on another device, an
// empty-text GIF, and the reasons a draft can't be opened.
private val FixtureDrafts =
    persistentListOf(
        savedDraftFixture(
            id = "link",
            text = "Thinking about the fold transition animation, and whether the hinge angle should drive it directly instead of a timer.",
            updatedAt = Instant.parse("2026-11-29T10:00:00Z"),
            linkUri = "https://developer.android.com/develop/ui/compose/layouts/adaptive",
        ),
        savedDraftFixture(
            id = "quote",
            text = "Great write-up on scene strategies",
            updatedAt = Instant.parse("2026-11-28T12:00:00Z"),
            postCount = 3,
            hasQuote = true,
        ),
        savedDraftFixture(
            id = "images",
            text = "Sunset from the ferry",
            updatedAt = Instant.parse("2026-11-27T09:00:00Z"),
            media = DraftMedia.OnThisDevice(imageCount = 3, missingCount = 0),
        ),
        savedDraftFixture(
            id = "elsewhere",
            text = "Trip photos",
            updatedAt = Instant.parse("2026-11-12T12:00:00Z"),
            media = DraftMedia.OnOtherDevice(imageCount = 2, videoCount = 0, deviceName = "Google Pixel 8"),
        ),
        savedDraftFixture(
            id = "gif",
            text = "",
            updatedAt = Instant.parse("2026-11-10T12:00:00Z"),
            linkUri = "https://static.klipy.com/ii/abc/wave.gif?ww=400&hh=300",
        ),
        savedDraftFixture(
            id = "thread",
            text = "Notes from the conference, part 1",
            updatedAt = Instant.parse("2026-11-09T12:00:00Z"),
            postCount = 26,
            blocker = DraftBlocker.TooManyPosts,
        ),
        savedDraftFixture(
            id = "warning",
            text = "Not for the timeline",
            updatedAt = Instant.parse("2026-11-08T12:00:00Z"),
            blocker = DraftBlocker.ContentWarning,
        ),
    )

@Composable
private fun DraftsFixture(
    state: DraftsState,
    showDeleteError: Boolean = false,
) {
    CompositionLocalProvider(LocalClock provides FixtureClock) {
        NubecitaCanvasPreviewTheme {
            DraftsPickerContent(
                state = state,
                onDraftClick = {},
                onDeleteClick = {},
                onDeleteConfirm = {},
                onDeleteDismiss = {},
                onRetry = {},
                onLoadMore = {},
                showDeleteError = showDeleteError,
            )
        }
    }
}

@PreviewTest
@PreviewNubecitaScreenPreviews
@Composable
private fun DraftsPickerPopulatedPreviews() {
    DraftsFixture(DraftsState(status = DraftsLoadStatus.Idle, drafts = FixtureDrafts))
}

@PreviewTest
@Preview(name = "drafts-populated-es", showBackground = true, widthDp = 360, heightDp = 800, locale = "b+es+419")
@Preview(name = "drafts-populated-pt", showBackground = true, widthDp = 360, heightDp = 800, locale = "pt-rBR")
@Composable
private fun DraftsPickerPopulatedLocalizedPreviews() {
    DraftsFixture(DraftsState(status = DraftsLoadStatus.Idle, drafts = FixtureDrafts))
}

@PreviewTest
@Preview(name = "drafts-loading-light", showBackground = true, widthDp = 360, heightDp = 360)
@Composable
private fun DraftsPickerLoadingPreview() {
    DraftsFixture(DraftsState(status = DraftsLoadStatus.InitialLoading))
}

@PreviewTest
@Preview(name = "drafts-empty-light", showBackground = true, widthDp = 360, heightDp = 360)
@Preview(name = "drafts-empty-dark", showBackground = true, widthDp = 360, heightDp = 360, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DraftsPickerEmptyPreview() {
    DraftsFixture(DraftsState(status = DraftsLoadStatus.Idle))
}

@PreviewTest
@Preview(name = "drafts-error-light", showBackground = true, widthDp = 360, heightDp = 360)
@Preview(name = "drafts-error-dark", showBackground = true, widthDp = 360, heightDp = 360, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DraftsPickerErrorPreview() {
    DraftsFixture(DraftsState(status = DraftsLoadStatus.InitialError))
}

// A row with its delete in flight is dimmed, and the last delete's failure is
// spelled out under the title.
@PreviewTest
@Preview(name = "drafts-deleting-and-delete-error-light", showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun DraftsPickerDeletingPreview() {
    DraftsFixture(
        state =
            DraftsState(
                status = DraftsLoadStatus.Idle,
                drafts = persistentListOf(FixtureDrafts[0], FixtureDrafts[1]),
                deletingIds = persistentSetOf("quote"),
            ),
        showDeleteError = true,
    )
}

// The second row is asking about its own deletion: the question and its two
// answers stand where the draft was, and the rows around it are untouched.
private val AskingState =
    DraftsState(
        status = DraftsLoadStatus.Idle,
        drafts = persistentListOf(FixtureDrafts[0], FixtureDrafts[1], FixtureDrafts[2]),
        pendingDelete = FixtureDrafts[1],
    )

@PreviewTest
@Preview(name = "drafts-asking-to-delete-light", showBackground = true, widthDp = 360, heightDp = 480)
@Preview(
    name = "drafts-asking-to-delete-dark",
    showBackground = true,
    widthDp = 360,
    heightDp = 480,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
// The longest labels on the narrowest window: the words have to wrap beside
// "Cancelar" and "Eliminar" without pushing either off the row.
@Preview(name = "drafts-asking-to-delete-es", showBackground = true, widthDp = 360, heightDp = 480, locale = "b+es+419")
@Preview(name = "drafts-asking-to-delete-pt", showBackground = true, widthDp = 360, heightDp = 480, locale = "pt-rBR")
@Composable
private fun DraftsPickerAskingToDeletePreviews() {
    DraftsFixture(AskingState)
}

// The list as a page inside the composer's card on a wide window (the card is
// 640dp wide): a top bar with the way back, no second title, no card on a card.
@PreviewTest
@Preview(name = "drafts-page-light", showBackground = true, widthDp = 640, heightDp = 720)
@Preview(
    name = "drafts-page-dark",
    showBackground = true,
    widthDp = 640,
    heightDp = 720,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DraftsPagePreviews() {
    CompositionLocalProvider(LocalClock provides FixtureClock) {
        NubecitaCanvasPreviewTheme {
            DraftsPage(
                state = AskingState.copy(drafts = FixtureDrafts),
                onBack = {},
                onDraftClick = {},
                onDeleteClick = {},
                onDeleteConfirm = {},
                onDeleteDismiss = {},
                onRetry = {},
                onLoadMore = {},
            )
        }
    }
}
