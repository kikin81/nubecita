package net.kikin.nubecita.feature.livenow.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.kikin.nubecita.designsystem.component.NubecitaAsyncImage
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.designsystem.component.VerificationBadge
import net.kikin.nubecita.designsystem.component.avatarFallbackFor
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.semanticColors

internal object LiveNowTestTags {
    const val CARD = "live_now_card"
    const val WATCH = "live_now_watch"
    const val OPEN_PROFILE = "live_now_open_profile"
    const val REPORT = "live_now_report"
    const val WATCH_FAILED = "live_now_watch_failed"
}

/**
 * The live card's body, as `adaptiveSheet()` asks for it: no sheet, scrim or
 * dialog of its own, no top padding (the sheet's handle or the dialog card
 * provides it), wraps its height, and no vertical scroll (the scene scrolls it
 * when it is taller than the window).
 */
@Composable
internal fun LiveNowContent(
    state: LiveNowState,
    onWatch: () -> Unit,
    onOpenProfile: () -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = CardPadding, end = CardPadding, bottom = CardPadding)
                .testTag(LiveNowTestTags.CARD),
    ) {
        StreamPreview(thumbUrl = state.thumbUrl)
        Spacer(Modifier.height(16.dp))
        Text(
            text = state.title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = state.domain,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            // A host too long for the line loses its start, not its end: the end
            // is the site ("…stream.place"), which is what says where this goes.
            overflow = TextOverflow.StartEllipsis,
        )
        Spacer(Modifier.height(20.dp))
        WatchButton(domain = state.domain, onClick = onWatch)
        if (state.watchFailed) {
            Text(
                text = stringResource(R.string.livenow_could_not_open),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier =
                    Modifier
                        .padding(top = 8.dp)
                        .testTag(LiveNowTestTags.WATCH_FAILED)
                        .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(20.dp))
        HorizontalDivider()
        Spacer(Modifier.height(16.dp))
        AuthorRow(state = state, onOpenProfile = onOpenProfile)
        if (state.canReport) {
            TextButton(
                onClick = onReport,
                modifier =
                    Modifier
                        .align(Alignment.End)
                        .padding(top = 4.dp)
                        .testTag(LiveNowTestTags.REPORT),
            ) {
                Text(stringResource(R.string.livenow_report))
            }
        }
    }
}

@Composable
private fun StreamPreview(thumbUrl: String?) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (thumbUrl != null) {
            // A failed load leaves the same block NubecitaAsyncImage paints while loading.
            NubecitaAsyncImage(
                model = thumbUrl,
                contentDescription = stringResource(R.string.livenow_thumbnail_description),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            NubecitaIcon(
                name = NubecitaIconName.Theaters,
                contentDescription = null,
                opticalSize = 48.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center).size(48.dp),
            )
        }
        LiveBadge(modifier = Modifier.align(Alignment.TopStart).padding(12.dp))
    }
}

/**
 * The LIVE pill on the preview: the profile's pill without its outline, which
 * there separates it from the burst. Silent to a screen reader, which has just
 * been told the account is live by the avatar that opened the card.
 */
@Composable
private fun LiveBadge(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .background(MaterialTheme.semanticColors.liveAccent, CircleShape)
                .heightIn(min = 20.dp)
                .padding(horizontal = 9.dp)
                .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.livenow_badge),
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                ),
            color = MaterialTheme.semanticColors.onLiveAccent,
            maxLines = 1,
        )
    }
}

@Composable
private fun WatchButton(
    domain: String,
    onClick: () -> Unit,
) {
    // Says where it goes and that it leaves the app; the visible label stays short.
    val description = stringResource(R.string.livenow_watch_description, domain)
    Button(
        onClick = onClick,
        modifier =
            Modifier
                .fillMaxWidth()
                .testTag(LiveNowTestTags.WATCH)
                .semantics { contentDescription = description },
    ) {
        NubecitaIcon(
            name = NubecitaIconName.PlayArrow,
            contentDescription = null,
            filled = true,
            opticalSize = 20.dp,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.livenow_watch))
    }
}

@Composable
private fun AuthorRow(
    state: LiveNowState,
    onOpenProfile: () -> Unit,
) {
    // At large text the button would leave the name a few letters, so it moves
    // under the author and takes the full width.
    val stacked = LocalDensity.current.fontScale >= STACKED_AUTHOR_ROW_FONT_SCALE
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The name beside it says who this is; the picture adds nothing to read.
            NubecitaAvatar(
                model = state.avatarUrl,
                contentDescription = null,
                fallback = avatarFallbackFor(did = state.did, handle = state.handle, displayName = state.displayName),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.displayName.ifBlank { state.handle },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    VerificationBadge(badge = state.verifiedBadge, modifier = Modifier.padding(start = 4.dp))
                }
                Text(
                    text = "@${state.handle}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!stacked) {
                Spacer(Modifier.width(8.dp))
                OpenProfileButton(onClick = onOpenProfile)
            }
        }
        if (stacked) {
            Spacer(Modifier.height(12.dp))
            OpenProfileButton(onClick = onOpenProfile, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun OpenProfileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.testTag(LiveNowTestTags.OPEN_PROFILE),
    ) {
        Text(text = stringResource(R.string.livenow_open_profile), maxLines = 1)
    }
}

private val CardPadding = 24.dp
private const val STACKED_AUTHOR_ROW_FONT_SCALE = 1.3f
