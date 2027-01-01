package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.app.bsky.richtext.FacetByteSlice
import io.github.kikin81.atproto.app.bsky.richtext.FacetFeaturesUnion
import io.github.kikin81.atproto.app.bsky.richtext.FacetLink
import io.github.kikin81.atproto.app.bsky.richtext.FacetMention
import io.github.kikin81.atproto.app.bsky.richtext.FacetTag
import io.github.kikin81.atproto.compose.appendBlueskyText
import io.github.kikin81.atproto.runtime.Did
import io.github.kikin81.atproto.runtime.Uri
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.time.rememberRelativeTimeText
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.data.models.ImageUi
import net.kikin.nubecita.data.models.MediaContentWarning
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostTranslationUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.QuotedPostUi
import net.kikin.nubecita.data.models.ThreadPositionUi
import net.kikin.nubecita.data.models.VerifiedBadge
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.data.models.linkCardTarget
import net.kikin.nubecita.data.models.mediaContentWarning
import net.kikin.nubecita.data.models.video
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.adaptive.readableWidth
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.input.LocalKeyboardFocusAnchors
import net.kikin.nubecita.designsystem.input.isPlainPress
import net.kikin.nubecita.designsystem.input.onSecondaryClick
import net.kikin.nubecita.designsystem.input.onSecondaryClickAt
import net.kikin.nubecita.designsystem.semanticColors
import net.kikin.nubecita.designsystem.sizing
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * Canonical Bluesky post-rendering composable for nubecita.
 *
 * Stateless — owns no `remember`-d state beyond what's needed for sub-component
 * memoization (`rememberBlueskyAnnotatedString`'s memo, the relative-time
 * ticker). Callers retain ownership of viewer state on their own [PostUi]
 * instances; toggling like/repost fires the callback only — PostCard does NOT
 * flip locally. The host VM produces a new [PostUi] with an updated
 * [ViewerStateUi] in response.
 *
 * **Loaded-state-only.** PostCard renders one post that has data. Loading is
 * the host's job (substitute `PostCardShimmer()`); errors and empty states
 * are list-level concerns owned by the screen, not parameters here. See the
 * `add-postcard-component` openspec change, design Decision 9.
 *
 * **Supported embed types.**
 * - `EmbedUi.Empty` — no embed slot rendered
 * - `EmbedUi.Images` — 1–4 images via [PostCardImageEmbed]
 * - `EmbedUi.Video` — host-supplied via [videoEmbedSlot]
 * - `EmbedUi.External` — native link-preview card via [PostCardExternalEmbed]
 * - `EmbedUi.Unsupported` — deliberate-degradation chip via [PostCardUnsupportedEmbed]
 *
 * **Deferred embeds** (each tracked under its own bd ticket):
 * - quoted posts (record) — nubecita-6vq
 * - record-with-media — nubecita-umn
 *
 * Until those land, PostCard renders the Unsupported chip for them.
 *
 * **Why `videoEmbedSlot` is a slot, not internal.** The video render
 * composable (`PostCardVideoEmbed`) lives in `:feature:feed:impl` because
 * it's screen-coordinator-aware (binds the FeedScreen-scoped
 * `FeedVideoPlayerCoordinator`'s shared `ExoPlayer`). Module dependency
 * direction is `:feature:feed:impl → :designsystem` and never the
 * reverse, so PostCard cannot import the feature-impl video composable
 * directly. Hosts that render video (the feed) supply a real slot;
 * hosts that don't (previews, design-system tests, the post-detail
 * screen which has its own player) leave [videoEmbedSlot] null and the
 * embed slot renders nothing — no spacer, no surface — so a video post
 * collapses cleanly to the post text + action row.
 */
@Composable
fun PostCard(
    post: PostUi,
    modifier: Modifier = Modifier,
    callbacks: PostCallbacks = PostCallbacks.None,
    connectAbove: Boolean = false,
    connectBelow: Boolean = false,
    videoEmbedSlot: (@Composable (EmbedUi.Video, cover: MediaCover?) -> Unit)? = null,
    quotedVideoEmbedSlot: (@Composable (QuotedEmbedUi.Video) -> Unit)? = null,
    onImageClick: ((imageIndex: Int) -> Unit)? = null,
    onQuotedImageClick: ((quotedPostUri: String, imageIndex: Int) -> Unit)? = null,
    animateLikeTap: Boolean = false,
    animateRepostTap: Boolean = false,
    bodyMatch: String? = null,
    isMediaRevealed: Boolean = false,
    onRevealMedia: () -> Unit = {},
    /**
     * Translation state for this post, or null to say nothing about it.
     *
     * Null by default so every surface that does not translate — post detail,
     * profile, notifications, bookmarks, search, widgets, Wear — renders
     * exactly as before and its screenshot baselines do not churn.
     */
    translation: PostTranslationUi? = null,
    /** Tapped the translate chip. */
    onTranslate: () -> Unit = {},
    /** Tapped "Show original" or "Show translation". */
    onToggleTranslation: () -> Unit = {},
    /**
     * The colour of the surface this card is drawn on, used for the thin ring
     * between a live author's picture and the live mark. Unspecified means
     * `colorScheme.surface`, which is what every post list uses today; a host
     * that paints its cards another colour passes that colour.
     */
    avatarGapColor: Color = Color.Unspecified,
) {
    // Read once when the row appears, and the clock only for an author who has
    // a status at all; the tap asks the clock again. No ticker:
    // a status that ends while the row is on screen keeps its mark until the
    // row is next composed, and its tap already opens the profile.
    val isLive = remember(post.author.liveStatus) { post.author.liveStatus?.isLiveAt(Clock.System.now()) == true }
    // PostCard uses NubecitaAvatar (40dp) with 20dp horizontal + 14dp vertical
    // padding, so the avatar center is at x = 20 + 20 = 40dp, NOT the
    // threadConnector default of 42dp. Override the gutter geometry here so
    // the connector lines visually pass through the avatar center.
    //
    // avatarTop / avatarBottom intentionally leave a ~6dp gap on each side
    // of the avatar so the line doesn't touch the avatar circle — matches
    // TikTok's threaded-reply look (cleaner than bsky-style flush-to-avatar).
    // Avatar occupies y=14 to y=54; the line above ends at y=8, the line
    // below starts at y=60. A live avatar's mark reaches 6.7dp further (to
    // y=7.3 and y=60.7), and its LIVE pill ends in a flat edge at y=60.7 with
    // a 1.5dp outline below that, so there the lines stop at y=4 and y=66.
    val connectorModifier =
        if (connectAbove || connectBelow) {
            Modifier.threadConnector(
                connectAbove = connectAbove,
                connectBelow = connectBelow,
                color = MaterialTheme.colorScheme.outlineVariant,
                gutterX = 40.dp,
                avatarTop = if (isLive) 4.dp else 8.dp,
                avatarBottom = if (isLive) 66.dp else 60.dp,
            )
        } else {
            Modifier
        }
    // Shared by the card's ripple and its keyboard / controller focus ring.
    val cardInteractionSource = remember { MutableInteractionSource() }
    val keyboardShortcuts = rememberPostKeyboardShortcuts(post, callbacks)
    val overflowMenu = rememberPostOverflowMenu(post.id, callbacks)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(keyboardShortcuts.handler)
                .then(overflowMenu?.secondaryClick ?: IgnoreSecondaryClick),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(keyboardShortcuts.cardFocusTarget)
                    .postAccessibilityActions(post, callbacks)
                    .clickable(
                        interactionSource = cardInteractionSource,
                        indication = ripple(),
                        onClick = { callbacks.onTap(post) },
                    ).indication(
                        cardInteractionSource,
                        FocusRingIndication(RectangleShape, MaterialTheme.colorScheme.onSurface),
                    )
                    // After the click target, so a press, a hover and the focus ring fill the
                    // pane while the content and its thread line stay in the column.
                    .readableWidth(MaterialTheme.sizing.readableWidth)
                    .then(connectorModifier)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            post.repostedBy?.let { name ->
                RepostedByLine(name = name, modifier = Modifier.padding(start = 56.dp, bottom = 4.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // The avatar and the author line each draw the card's focus ring
                // (outside themselves: their content runs to their edges) as well as
                // the ripple, whose 10% focus layer alone is too faint to find.
                val focusRingColor = MaterialTheme.colorScheme.onSurface
                // A live avatar is the same 40dp node in the same place: the mark and
                // its LIVE pill are drawn outside it and take no room. Its tap target is Compose's
                // 48dp minimum, centred on it, which ends 8dp short of the author line.
                NubecitaAvatar(
                    model = post.author.avatarUrl,
                    contentDescription =
                        if (isLive) {
                            stringResource(R.string.postcard_live_avatar_description, post.author.displayName)
                        } else {
                            post.author.displayName
                        },
                    modifier =
                        Modifier
                            .keyboardFocusRing(
                                CircleShape,
                                focusRingColor,
                                outset = if (isLive) LiveAvatarFocusRingOutset else OutsideFocusRingOutset,
                                fixtureTarget = FixtureFocus.Avatar,
                            ).clickable(
                                onClickLabel =
                                    if (isLive && callbacks.onLiveAvatarTap != null) {
                                        stringResource(R.string.postcard_live_avatar_click_label)
                                    } else {
                                        null
                                    },
                            ) { callbacks.avatarTap(post.author) },
                    live = isLive,
                    liveGapColor = avatarGapColor,
                )
                // weight(1f) — claim the remaining width after the avatar. Was
                // fillMaxWidth() which overflows past the avatar on narrow screens.
                Column(modifier = Modifier.weight(1f)) {
                    // The whole author identity row (name · @handle · time) opens the
                    // author's profile, same target as the avatar. Nested inside the
                    // card's onTap clickable, so this consumes the tap first. Only
                    // 19–23dp tall: keepsMinimumTouchTargetInOverlap lets Compose's own
                    // touch target keep the strip it shares with the body below, and
                    // ProvideTallerTouchTarget keeps it 48dp when the card clips it.
                    ProvideTallerTouchTarget {
                        AuthorLine(
                            post = post,
                            modifier =
                                Modifier
                                    .keepsMinimumTouchTargetInOverlap()
                                    .keyboardFocusRing(AuthorLineFocusShape, focusRingColor, outset = OutsideFocusRingOutset, fixtureTarget = FixtureFocus.AuthorLine)
                                    .clickable { callbacks.onAuthorTap(post.author) },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    // The original renders first and stays until a
                    // translation actually arrives; a card is never blank
                    // while something is in flight.
                    val shown = translation as? PostTranslationUi.Shown
                    BodyText(
                        text = shown?.text ?: post.text,
                        facets = shown?.facets ?: post.facets,
                        authorHandle = post.author.handle,
                        onFacetTap = callbacks.onFacetTap,
                        bodyMatch = bodyMatch,
                        shimmering = translation is PostTranslationUi.InProgress,
                        threadPosition = post.threadPosition,
                    )
                    if (translation != null) {
                        Spacer(Modifier.height(8.dp))
                        // The footer opts out of the 48dp minimum touch
                        // target. Inside a text column that minimum is not
                        // free: it reserved ~12dp of blank card above and
                        // below a 24dp pill, which measured 23dp / 30dp of
                        // air against the card's own 18dp body-to-actions
                        // rhythm. Opting out shrinks the target to the drawn
                        // pill — ~165x24dp, which clears WCAG 2.2 AA's 24x24
                        // minimum but not Material's 48dp recommendation.
                        // Scoped to this subtree, so PostStat and the rest of
                        // the action row keep theirs.
                        CompositionLocalProvider(
                            LocalMinimumInteractiveComponentSize provides Dp.Unspecified,
                        ) {
                            TranslationFooter(
                                translation = translation,
                                onTranslate = onTranslate,
                                onToggle = onToggleTranslation,
                            )
                        }
                    }
                    EmbedSlot(
                        embed = post.embed,
                        postUri = post.id,
                        callbacks = callbacks,
                        videoEmbedSlot = videoEmbedSlot,
                        quotedVideoEmbedSlot = quotedVideoEmbedSlot,
                        onImageClick = onImageClick,
                        onQuotedImageClick = onQuotedImageClick,
                        isMediaRevealed = isMediaRevealed,
                        onRevealMedia = onRevealMedia,
                        onSubscribe = callbacks.onSubscribe?.let { subscribe -> { subscribe(post) } },
                    )
                    // The viewer revealed media their content filters warn about:
                    // offer the settings page under it, so they can change the
                    // preference rather than re-reveal every time. Navigates only —
                    // never toggles a preference here.
                    val onOpenContentFilters = callbacks.onOpenContentFilters
                    if (isMediaRevealed &&
                        onOpenContentFilters != null &&
                        post.embed.hasRenderedMediaWarning(hasVideoSlot = videoEmbedSlot != null)
                    ) {
                        TextButton(onClick = onOpenContentFilters) {
                            Text(stringResource(R.string.media_warning_settings))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    ActionRow(
                        post = post,
                        callbacks = callbacks,
                        overflowMenu = overflowMenu,
                        animateLikeTap = animateLikeTap,
                        animateRepostTap = animateRepostTap,
                    )
                }
            }
        }
        // A right-click's context menu, at the pointer. Composes nothing while it is closed.
        val onOverflowAction = callbacks.onOverflowAction
        if (onOverflowAction != null && overflowMenu != null) {
            PostContextMenu(post = post, menu = overflowMenu, onAction = { onOverflowAction(post, it) })
        }
    }
}

@Composable
private fun RepostedByLine(
    name: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        NubecitaIcon(
            name = NubecitaIconName.Repeat,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            opticalSize = TranslateChipIconSize,
        )
        Text(
            text = stringResource(R.string.postcard_reposted_by, name),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AuthorLine(
    post: PostUi,
    modifier: Modifier = Modifier,
) {
    val timestamp by rememberRelativeTimeText(then = post.createdAt)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Unverified (the vast majority) keeps the original flat layout so every
        // existing PostCard baseline stays byte-identical: the display-name Text is
        // a direct, unweighted child. The verified case groups [name + badge] in an
        // UNWEIGHTED inner Row: like the unverified name it's measured up to the
        // full available width, and the weighted handle then takes whatever remains
        // — so a short name leaves the handle its full slot (timestamp pinned) and a
        // long name ellipsizes and squeezes the handle, exactly the unverified
        // name-priority behavior. Inside the group the name has weight(1f, fill =
        // false) so it ellipsizes to fit while the fixed badge keeps its size,
        // staying visible ahead of the handle. (nubecita-vw45.5, resolving the .2
        // clip.) The badge is non-interactive here: a tap falls through to the card.
        if (post.author.verifiedBadge == VerifiedBadge.None) {
            Text(
                text = post.author.displayName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    modifier = Modifier.weight(1f, fill = false),
                    text = post.author.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                VerificationBadge(badge = post.author.verifiedBadge)
            }
        }
        // weight(1f) — handle claims ALL remaining space after displayName +
        // timestamp take their intrinsic widths. Text aligns left within its
        // slot, so a short handle hugs the displayName and the timestamp
        // stays right-pinned. A long handle ellipsizes only when its content
        // would overflow the full available slot — never earlier. The prior
        // weight(1f, fill = false) + Spacer(weight(1f)) split forced a 50/50
        // contention that ellipsized handles much earlier than necessary
        // (kikin81/nubecita#54 review feedback).
        Text(
            text = stringResource(R.string.postcard_handle, post.author.handle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(R.string.postcard_relative_time, timestamp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (post.editedAt != null) EditedMarker()
    }
}

@Composable
internal fun BodyText(
    text: String,
    facets: kotlinx.collections.immutable.ImmutableList<Facet>,
    authorHandle: String,
    onFacetTap: (FacetTarget) -> Unit,
    bodyMatch: String? = null,
    shimmering: Boolean = false,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    threadPosition: ThreadPositionUi? = null,
) {
    val annotated =
        rememberTappableBlueskyAnnotatedString(
            text = text,
            facets = facets,
            onFacetTap = onFacetTap,
            authorHandle = authorHandle,
        )
    val highlightBackground = MaterialTheme.colorScheme.primaryContainer
    val highlightColor = MaterialTheme.colorScheme.onPrimaryContainer
    // Two full-text lowercase() passes: computed once per input, not on every composition.
    val withHighlight =
        remember(annotated, bodyMatch, highlightBackground, highlightColor) {
            annotated.withMatchHighlight(
                match = bodyMatch,
                highlightStyle = SpanStyle(background = highlightBackground, color = highlightColor),
            )
        }
    // The thread pill rides in an inline slot after the last word, so it wraps
    // with the text. With no position the string and the (empty) inline map are
    // exactly what this Text was given before the pill existed.
    val spokenPosition =
        threadPosition?.let { stringResource(R.string.thread_position_a11y, it.index, it.count) }
    val body =
        remember(withHighlight, spokenPosition) {
            if (spokenPosition != null) withHighlight.withThreadPositionSlot(spokenPosition) else withHighlight
        }
    Text(
        text = body,
        style = style,
        inlineContent = rememberThreadPositionInlineContent(threadPosition),
        modifier =
            Modifier
                .testTag(PostCardTestTags.BODY)
                // Shimmer OVER the original rather than replacing it with
                // placeholder bars: the body keeps its real height, so the
                // swap when the translation lands does not reflow the list
                // under the reader's thumb.
                .then(if (shimmering) Modifier.shimmer() else Modifier),
    )
}

/**
 * The line under a translated — or translatable — post body.
 *
 * Attribution is not decoration. ML Kit's terms require visible credit, and
 * on-device `ja→en` is materially rougher than the cloud translator a reader
 * may be comparing it against, so naming the engine and keeping the original
 * one tap away is part of being honest about what they are reading.
 */
@Composable
internal fun TranslationFooter(
    translation: PostTranslationUi,
    onTranslate: () -> Unit,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Keyed on the Compose-propagated locale, not captured from
    // Locale.getDefault() once: the same rule rememberCompactCount and
    // VerificationSheet follow. A post's source language never changes, so
    // keying on it alone would cache the first locale's name forever — and it
    // would make this card's screenshot depend on the host JVM's default
    // rather than the locale the test renders in.
    val locale = LocalLocale.current.platformLocale
    val language =
        remember(translation.sourceLanguage, locale) {
            Locale
                .forLanguageTag(translation.sourceLanguage)
                .getDisplayLanguage(locale)
                .ifBlank { translation.sourceLanguage }
        }
    when (translation) {
        is PostTranslationUi.Offered, is PostTranslationUi.OriginalShown ->
            TranslateChip(
                label =
                    if (translation is PostTranslationUi.OriginalShown) {
                        stringResource(R.string.post_show_translation)
                    } else {
                        stringResource(R.string.post_translate_from, language)
                    },
                onClick = if (translation is PostTranslationUi.OriginalShown) onToggle else onTranslate,
                modifier = modifier,
            )

        is PostTranslationUi.WaitingForWifi ->
            // Says why nothing is happening. A chip that silently does nothing
            // when tapped reads as a broken feature, and the download really is
            // deferred rather than failed.
            TranslateChip(
                label = stringResource(R.string.post_translation_waiting_wifi),
                onClick = null,
                modifier = modifier,
            )

        is PostTranslationUi.Downloading ->
            TranslateChip(
                label = stringResource(R.string.post_translation_downloading),
                onClick = null,
                busy = true,
                modifier = modifier,
            )

        is PostTranslationUi.InProgress -> Unit

        is PostTranslationUi.Shown ->
            Row(
                modifier = modifier,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.post_translated_from, language),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val showOriginal = stringResource(R.string.post_show_original)
                Text(
                    text = showOriginal,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier =
                        Modifier
                            // The footer opts out of the 48dp minimum, so this
                            // bare text link would otherwise be a 16dp-tall
                            // target. The padding is inside the clickable, so
                            // it is target area, and brings it to 24dp — WCAG
                            // 2.2 AA's floor.
                            .keyboardFocusRing(
                                ShowOriginalFocusShape,
                                MaterialTheme.colorScheme.onSurface,
                                outset = OutsideFocusRingOutset,
                                fixtureTarget = FixtureFocus.ShowOriginal,
                            ).clickable(role = Role.Button, onClickLabel = showOriginal, onClick = onToggle)
                            .padding(vertical = 4.dp),
                )
            }
    }
}

// Focus rings drawn outside the author line and "Show original": neither has
// padding of its own for an inset ring to sit in.
private val AuthorLineFocusShape = RoundedCornerShape(8.dp)
private val ShowOriginalFocusShape = RoundedCornerShape(8.dp)

// Named like NubecitaLinkChip's ChipMinHeight / ChipIconSize, so the two chip
// shapes in the design system read the same way. The values differ on purpose:
// this chip sits inside a text column rather than beside an embed, so it is
// deliberately tighter than the link chip.
private val TranslateChipShape = RoundedCornerShape(percent = 50)
private val TranslateChipBorderWidth = 1.dp
private val TranslateChipIconSize = 14.dp
private val TranslateChipSpinnerStroke = 2.dp
private val TranslateChipHorizontalPadding = 10.dp
private val TranslateChipVerticalPadding = 4.dp
private val TranslateChipGap = 5.dp

/**
 * The translate affordance: a chip on the card, not a row in the overflow
 * sheet.
 *
 * On the card because a reader has to be able to see that a post *can* be
 * translated without opening a menu — the discovery path for the whole feature
 * runs through this chip.
 */
@Composable
private fun TranslateChip(
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    Row(
        modifier =
            modifier
                // Kept so the chip still honours the minimum wherever a
                // caller has not opted out; PostCard's footer scopes
                // LocalMinimumInteractiveComponentSize to Unspecified because
                // the reserved space reads as a hole in a text column.
                .minimumInteractiveComponentSize()
                .clip(TranslateChipShape)
                .border(
                    width = TranslateChipBorderWidth,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = TranslateChipShape,
                ).then(
                    if (onClick != null) {
                        // Role + label so TalkBack announces "Translate from
                        // Japanese, button" rather than reading the row's text
                        // with no indication it does anything, matching
                        // PostStat's contract. The focus ring sits inside the pill
                        // (it is clipped) over the 1dp border.
                        Modifier
                            .keyboardFocusRing(TranslateChipShape, MaterialTheme.colorScheme.onSurface, fixtureTarget = FixtureFocus.TranslateChip)
                            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                    } else {
                        Modifier
                    },
                ).padding(horizontal = TranslateChipHorizontalPadding, vertical = TranslateChipVerticalPadding)
                .testTag(PostCardTestTags.TRANSLATE_CHIP),
        horizontalArrangement = Arrangement.spacedBy(TranslateChipGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            // nubecita-allow-raw-progress: a 14dp in-chip spinner standing in
            // for the globe; the wavy indicator doesn't read at this size.
            CircularProgressIndicator(
                modifier = Modifier.size(TranslateChipIconSize),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = TranslateChipSpinnerStroke,
            )
        } else {
            NubecitaIcon(
                name = NubecitaIconName.Language,
                contentDescription = null,
                // opticalSize, not Modifier.size: the glyph renders through `Text`,
                // so its drawn size follows the font size this parameter sets.
                // A modifier only clamps the Box around it — the glyph kept its
                // 24dp default and overflowed the pill's padding onto the border.
                opticalSize = TranslateChipIconSize,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color =
                if (onClick != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
}

/**
 * Bluesky post body as a tappable [AnnotatedString]. Reuses the atproto SDK's
 * [appendBlueskyText] primitive (which owns the UTF-8-byte → char index math) and
 * layers a Compose [LinkAnnotation.Clickable] over each mention/link/tag facet so
 * `Text(...)` makes them tappable natively — each facet is its own span, so
 * multiple mentions in one post each route to their own target with no manual
 * hit-testing. [authorHandle] (the account whose text this is) rides along on
 * [FacetTarget.Tag] so the Hashtag screen can offer a "From @author" filter.
 *
 * Memoized on its inputs (text, facets and styles); the tap listener reads
 * the latest [onFacetTap] via [rememberUpdatedState] so the string isn't rebuilt
 * when the host's lambda identity changes.
 *
 * **Pass [linkStyles] to restyle links.** Without it a web link rests underlined
 * in [linkStyle]'s colour — what Material's `Text` gives a bare `LinkAnnotation`
 * when that colour is the default `primary` — and a host on a coloured
 * background must pass its own. Mentions and tags always carry an explicit style.
 *
 * Every span also gets [focusedLinkStyle] (a highlight behind the span plus an
 * underline) while it holds keyboard focus; a host's own [linkStyles] replaces
 * it for web links, so set a `focusedStyle` there too.
 *
 * Public because DM bubbles render the same richtext (`:feature:chats:impl`).
 * Sharing the builder is not just deduplication — it carries the http(s)-only
 * guard below, which matters more in a DM than in a post, since the facet comes
 * from whoever messaged you. Pass a [linkStyle] whose colour is legible against
 * the host's own background: `colorScheme.primary` fails AA on a
 * `primaryContainer` bubble (4.99:1 in the light scheme since the Azure
 * palette; it was 3.11:1 and below AA before, which is why this exists).
 */
@Composable
fun rememberTappableBlueskyAnnotatedString(
    text: String,
    facets: kotlinx.collections.immutable.ImmutableList<Facet>,
    onFacetTap: (FacetTarget) -> Unit,
    linkStyle: SpanStyle = SpanStyle(color = MaterialTheme.colorScheme.primary),
    linkStyles: TextLinkStyles? = null,
    authorHandle: String? = null,
    focusedLinkStyle: SpanStyle? = rememberLinkFocusedStyle(),
): AnnotatedString {
    // The listener reads the latest lambda so the string (memoized on the keys
    // below) isn't rebuilt when the host's onFacetTap identity changes.
    val latestOnFacetTap = rememberUpdatedState(onFacetTap)
    val shownFocusTag = LocalFocusShownInFixture.current?.linkTag
    return remember(text, facets, linkStyle, linkStyles, authorHandle, focusedLinkStyle, shownFocusTag) {
        buildTappableBlueskyAnnotatedString(
            text = text,
            facets = facets,
            linkStyle = linkStyle,
            linkStyles = linkStyles,
            authorHandle = authorHandle,
            focusedLinkStyle = focusedLinkStyle,
            shownFocusTag = shownFocusTag,
        ) { latestOnFacetTap.value(it) }
    }
}

/**
 * Pure builder behind [rememberTappableBlueskyAnnotatedString] — no Compose
 * runtime, so it's unit-testable: build with a capturing `onFacetTap`, pull the
 * link annotations off the result, and invoke each listener to assert the
 * target it routes to. Kept `internal` for the designsystem's own tests only.
 */
internal fun buildTappableBlueskyAnnotatedString(
    text: String,
    facets: kotlinx.collections.immutable.ImmutableList<Facet>,
    linkStyle: SpanStyle,
    linkStyles: TextLinkStyles? = null,
    authorHandle: String? = null,
    focusedLinkStyle: SpanStyle? = null,
    shownFocusTag: String? = null,
    onFacetTap: (FacetTarget) -> Unit,
): AnnotatedString {
    // Preserve the established rendering exactly — only tappability is new:
    //  - a @mention or #tag is color-only (no underline), matching the post header handle;
    //  - an inline link keeps the default link underline.
    // A bare LinkAnnotation underlines its span, so mentions need an explicit
    // textDecoration = None; links rest underlined in the link color — pixel-identical
    // to the previous non-tappable rendering. Built once per string and shared by every
    // span; only keyboard focus (focusedLinkStyle) changes how a span looks.
    val styles = PostTextLinkStyles(linkColor = linkStyle.color, focused = focusedLinkStyle)
    // shownFocusTag: a screenshot fixture draws every span of that kind ("mention",
    // "link", "tag") focused (LocalFocusShownInFixture). Null everywhere else.
    val mentionStyles = styles.mention.shownFocused("mention", shownFocusTag)
    val tagStyles = styles.mention.shownFocused("tag", shownFocusTag)
    val webLinkStyles = (linkStyles ?: styles.link)?.shownFocused("link", shownFocusTag)
    return buildAnnotatedString {
        appendBlueskyText(text, facets) { feature, startChar, endChar, _ ->
            when (feature) {
                is FacetMention -> {
                    addStyle(linkStyle, startChar, endChar)
                    val did = feature.did.raw
                    addLink(
                        LinkAnnotation.Clickable(tag = "mention", styles = mentionStyles) {
                            onFacetTap(FacetTarget.Mention(did))
                        },
                        startChar,
                        endChar,
                    )
                }
                is FacetLink -> {
                    addStyle(linkStyle, startChar, endChar)
                    val uri = feature.uri.raw
                    // Facet URIs are untrusted post content and may carry non-web
                    // schemes (intent:, market:, file:, …). Only make http(s) links
                    // tappable so a crafted post can't drive app-switching or a file
                    // probe when a host launches a Custom Tab; other schemes stay
                    // styled-but-inert (like a tag). The http(s)-only contract is
                    // enforced here, at the single source every host reads from.
                    if (uri.isHttpUri()) {
                        // `linkStyles` is load-bearing when non-null: our own link
                        // styles (or, with no focus style, the THEME's default
                        // TextLinkStyles) paint the link and override the
                        // addStyle(linkStyle) above. On a tinted container that is an
                        // accessibility bug — primary on primaryContainer measures
                        // 4.99:1 in the light scheme since the Azure palette, up from a
                        // sub-AA 3.11:1 — so hosts with a coloured
                        // background must pass their own (nubecita-io24.2).
                        addLink(
                            LinkAnnotation.Clickable(tag = "link", styles = webLinkStyles) {
                                onFacetTap(FacetTarget.Link(uri))
                            },
                            startChar,
                            endChar,
                        )
                    }
                }
                is FacetTag -> {
                    addStyle(linkStyle, startChar, endChar)
                    // Some clients publish the value with its '#'; normalize so the
                    // Hashtag screen always gets the bare tag (cashtags keep '$').
                    val tag = feature.tag.removePrefix("#")
                    if (tag.isNotEmpty()) {
                        addLink(
                            LinkAnnotation.Clickable(tag = "tag", styles = tagStyles) {
                                onFacetTap(FacetTarget.Tag(tag, authorHandle))
                            },
                            startChar,
                            endChar,
                        )
                    }
                }
                // Forward-compatible: an unknown facet feature stays plain text.
                is FacetFeaturesUnion.Unknown -> Unit
            }
        }
    }
}

// http/https only — the schemes the Custom Tab contract targets. Kept a pure
// string check (no android.net.Uri) so the designsystem's JVM unit tests can
// exercise it. Scheme comparison is case-insensitive per RFC 3986.
private fun String.isHttpUri(): Boolean = startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

@Composable
internal fun EmbedSlot(
    embed: EmbedUi,
    callbacks: PostCallbacks,
    videoEmbedSlot: (@Composable (EmbedUi.Video, cover: MediaCover?) -> Unit)?,
    quotedVideoEmbedSlot: (@Composable (QuotedEmbedUi.Video) -> Unit)?,
    onImageClick: ((imageIndex: Int) -> Unit)?,
    onQuotedImageClick: ((quotedPostUri: String, imageIndex: Int) -> Unit)?,
    isMediaRevealed: Boolean,
    onSubscribe: (() -> Unit)?,
    postUri: String? = null,
    onRevealMedia: () -> Unit,
) {
    // Build a cover from a media embed's precomputed warning + the per-post
    // reveal state. Null → render the media (no warning, or already revealed).
    // Top-level image / link / gif / video and a RecordWithMedia's media half
    // are all covered here; the video cover is handed to the host video slot so
    // the poster never fetches while covered. The quoted record's OWN media is
    // not covered yet — quoted-post labels aren't moderated (deferred follow-up).
    val coverFor = { warning: MediaContentWarning? ->
        warning.takeIf { !isMediaRevealed }?.let {
            // The settings link takes the reveal button's place only on a cover
            // that can't be revealed (the viewer's prefs hide it). An overridable
            // cover keeps just "Show anyway" — the cover is sized to the media, and
            // a wide image / link card is too short for two stacked buttons — and
            // offers the link below the media once revealed instead.
            MediaCover(it, onRevealMedia, onOpenSettings = if (it.overridable) null else callbacks.onOpenContentFilters)
        }
    }
    when (embed) {
        EmbedUi.Empty -> Unit
        is EmbedUi.ImageContainerEmbed -> {
            // Images (≤4) and Gallery (≤10) share the same carousel render path.
            Spacer(Modifier.height(10.dp))
            PostCardImageEmbed(
                items = embed.items,
                postUri = postUri,
                onImageClick = onImageClick,
                cover = coverFor(embed.contentWarning),
            )
        }
        is EmbedUi.Video -> {
            // No spacer when the host hasn't supplied a slot — the
            // embed renders nothing rather than reserving 10dp of
            // whitespace for a non-existent surface.
            if (videoEmbedSlot != null) {
                Spacer(Modifier.height(10.dp))
                videoEmbedSlot(embed, coverFor(embed.contentWarning))
            }
        }
        is EmbedUi.External -> {
            Spacer(Modifier.height(10.dp))
            PostCardExternalEmbed(
                uri = embed.uri,
                domain = embed.domain,
                title = embed.title,
                description = embed.description,
                thumbUrl = embed.thumbUrl,
                onTap = { uri -> callbacks.onExternalEmbedTap(uri, embed.linkCardTarget(uri)) },
                cover = coverFor(embed.contentWarning),
                standardSite = embed.standardSite,
                onSubscribe = onSubscribe,
            )
        }
        is EmbedUi.Gif -> {
            Spacer(Modifier.height(10.dp))
            PostCardGifEmbed(
                gifUrl = embed.gifUrl,
                aspectRatio = embed.aspectRatio,
                alt = embed.alt,
                cover = coverFor(embed.contentWarning),
            )
        }
        is EmbedUi.Record -> {
            Spacer(Modifier.height(10.dp))
            PostCardQuotedPost(
                quotedPost = embed.quotedPost,
                // Forward only when the host wired a real handler. Otherwise
                // the inner clickable would consume the gesture and do
                // nothing — the tap should fall through to the outer parent
                // onTap instead.
                onTap = callbacks.onQuotedPostTap?.let { tap -> { tap(embed.quotedPost) } },
                // A tap on the quoted post's OWN image opens the media viewer
                // for the quoted post (not the quoted-post detail). Bind the
                // quoted post's uri here so the host routes to the right post.
                onImageClick =
                    onQuotedImageClick?.let { cb -> { index -> cb(embed.quotedPost.uri, index) } },
                quotedVideoEmbedSlot = quotedVideoEmbedSlot,
            )
        }
        is EmbedUi.RecordCard -> {
            Spacer(Modifier.height(10.dp))
            PostCardRecordCard(card = embed, onTap = callbacks.onRecordCardTap)
        }
        is EmbedUi.RecordUnavailable -> {
            Spacer(Modifier.height(10.dp))
            PostCardRecordUnavailable(reason = embed.reason)
        }
        is EmbedUi.RecordWithMedia -> {
            Spacer(Modifier.height(10.dp))
            PostCardRecordWithMediaEmbed(
                record = embed.record,
                media = embed.media,
                // Only forward a tap target when the quoted record actually
                // resolved AND the host wired a real handler. RecordUnavailable
                // and the no-handler case both stay inert.
                onQuotedPostTap =
                    when (val r = embed.record) {
                        is EmbedUi.Record ->
                            callbacks.onQuotedPostTap?.let { tap -> { tap(r.quotedPost) } }
                        is EmbedUi.RecordCard,
                        is EmbedUi.RecordUnavailable,
                        -> null
                    },
                onRecordCardTap = callbacks.onRecordCardTap,
                // The media half is THIS post's own attachment → the outer
                // per-index image handler. The quoted record's own images →
                // the quoted-post-uri handler (bound only when the record
                // resolved). Both open the media viewer instead of bubbling
                // to a card tap.
                onMediaImageClick = onImageClick,
                onQuotedImageClick =
                    when (val r = embed.record) {
                        is EmbedUi.Record ->
                            onQuotedImageClick?.let { cb -> { index -> cb(r.quotedPost.uri, index) } }
                        is EmbedUi.RecordCard,
                        is EmbedUi.RecordUnavailable,
                        -> null
                    },
                onExternalMediaTap = { uri -> callbacks.onExternalEmbedTap(uri, embed.linkCardTarget(uri)) },
                videoEmbedSlot = videoEmbedSlot,
                quotedVideoEmbedSlot = quotedVideoEmbedSlot,
                // The media half (this post's own attachment) is covered per the
                // precomputed warning; the quoted record's own media is not (its
                // labels aren't moderated yet — deferred follow-up).
                mediaCover = coverFor(embed.media.contentWarning),
                onSubscribe = onSubscribe,
            )
        }
        is EmbedUi.Unsupported -> {
            Spacer(Modifier.height(10.dp))
            PostCardUnsupportedEmbed(typeUri = embed.typeUri)
        }
    }
}

// True when the embed's own media carries a content warning AND that media is
// actually on screen (a video only renders when the host supplied a slot).
private fun EmbedUi.hasRenderedMediaWarning(hasVideoSlot: Boolean): Boolean = mediaContentWarning != null && (video == null || hasVideoSlot)

@Composable
internal fun ActionRow(
    post: PostUi,
    callbacks: PostCallbacks,
    overflowMenu: PostOverflowMenu?,
    animateLikeTap: Boolean,
    animateRepostTap: Boolean,
) {
    // Reply / share are one-shot actions (Role.Button); like / repost are
    // toggles (Role.Switch). The toggle path announces on/off state via
    // PostStat's Modifier.toggleable, so the label here is the noun being
    // toggled ("Like", "Repost") — not the inverse-action verb ("Unlike").
    //
    // Counts pass through to PostStat as Long; PostStat composes the
    // locale-aware compact formatter and the digit-roll animation
    // (gated by `animateUserDelta` per the careful rule in
    // AnimatedCompactCount).
    // Cells spread across the full width with SpaceBetween. When they do not
    // all fit (a card in a ~250dp pane), counts give way before any button is
    // pushed out of the row, so the trailing overflow cell always stays in view
    // — see PostActionRowLayout. Cell count varies (overflow is conditional).
    PostActionRowLayout(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        PostStat(
            name = NubecitaIconName.ChatBubble,
            count = post.stats.replyCount.toLong(),
            accessibilityLabel =
                stringResource(
                    if (post.viewer.canViewerReply) {
                        R.string.postcard_action_reply
                    } else {
                        R.string.postcard_action_reply_disabled
                    },
                ),
            // Threadgate: the appview says this viewer can't reply, so the CTA is
            // inert + dimmed and the onReply callback never fires — no doomed
            // composer launch.
            enabled = post.viewer.canViewerReply,
            onClick = { callbacks.onReply(post) },
        )
        RepostAction(
            post = post,
            callbacks = callbacks,
            animateRepostTap = animateRepostTap,
        )
        PostStat(
            name = NubecitaIconName.Favorite,
            filled = post.viewer.isLikedByViewer,
            count = post.stats.likeCount.toLong(),
            accessibilityLabel = stringResource(R.string.postcard_action_like),
            active = post.viewer.isLikedByViewer,
            toggleable = true,
            // The dedicated like accent, NOT colorScheme.secondary. Like/repost are
            // independent per-action signals chosen to match the Bluesky/Twitter
            // convention, so they must not ride the brand accent — a themed secondary
            // makes a liked heart whatever hue the palette happens to use.
            activeColor = MaterialTheme.semanticColors.likeAccent,
            onClick = { callbacks.onLike(post) },
            iconAnimation = PostStatIconAnimation.Pop,
            animateUserDelta = animateLikeTap,
        )
        // Bookmark is a private toggle — icon only, no public count (matches the
        // official Bluesky action row). Toggle semantics (Role.Switch + on/off)
        // come from PostStat's toggleable path, same as like.
        PostStat(
            name = NubecitaIconName.Bookmark,
            filled = post.viewer.isBookmarked,
            count = null,
            accessibilityLabel = stringResource(R.string.postcard_action_bookmark),
            active = post.viewer.isBookmarked,
            toggleable = true,
            activeColor = MaterialTheme.colorScheme.primary,
            onClick = { callbacks.onBookmark(post) },
            iconAnimation = PostStatIconAnimation.Pop,
        )
        PostStat(
            name = NubecitaIconName.IosShare,
            count = null,
            accessibilityLabel = stringResource(R.string.postcard_action_share),
            onClick = { callbacks.onShare(post) },
            // Only opt into combinedClickable's long-press path when the
            // host actually supplied a handler — keeps PostCallbacks.None
            // call sites (previews, non-feed hosts) on the plain clickable
            // path so TalkBack doesn't advertise a no-op long-press.
            onLongClick = callbacks.onShareLongPress?.let { handler -> { handler(post) } },
            onLongClickLabel = stringResource(R.string.postcard_action_copy_link),
        )
        // 5th action-row cell: overflow menu. Suppressed entirely when
        // the host hasn't wired `onOverflowAction` — mirrors the
        // `onQuotedPostTap == null` and `onShareLongPress == null`
        // suppression patterns. Hosts opt in by passing a non-null
        // handler; [rememberPostOverflowMenu] is non-null exactly then.
        val onOverflowAction = callbacks.onOverflowAction
        if (onOverflowAction != null && overflowMenu != null) {
            PostOverflowAffordance(
                post = post,
                menu = overflowMenu,
                onAction = { onOverflowAction(post, it) },
            )
        }
    }
}

/**
 * The repost action-row cell. Two interaction modes:
 *
 * - **Plain toggle** (default) — when [PostCallbacks.onQuote] is unwired, or the
 *   post has quoting disabled (`viewer.canViewerQuote == false`). A single tap
 *   toggles repost via [PostCallbacks.onRepost]. Identical to the pre-quote
 *   behavior, including the `Role.Switch` on/off a11y semantics.
 * - **Sheet** — when quoting is wired AND permitted. A single tap opens a
 *   [PostRepostSheet] offering "Repost"/"Undo repost" + "Quote post"; a long-press
 *   performs the repost toggle directly (the power-user shortcut). Every action
 *   stays reachable via the sheet, so long-press is purely additive.
 *
 * The icon tints to `tertiary` while [PostUi.viewer]`.isRepostedByViewer` in both
 * modes, and spins on activate.
 */
@Composable
private fun RepostAction(
    post: PostUi,
    callbacks: PostCallbacks,
    animateRepostTap: Boolean,
) {
    val isReposted = post.viewer.isRepostedByViewer
    val repostLabel =
        stringResource(
            if (isReposted) R.string.postcard_action_undo_repost else R.string.postcard_action_repost,
        )
    val onQuote = callbacks.onQuote
    // Sheet only when there's actually a Quote option to offer — wired AND the
    // post permits quoting (read-side postgate). Otherwise a single-row sheet
    // would be pointless, so fall back to the direct toggle.
    val showSheet = onQuote != null && post.viewer.canViewerQuote
    if (!showSheet) {
        PostStat(
            name = NubecitaIconName.Repeat,
            count = post.stats.repostCount.toLong(),
            accessibilityLabel = stringResource(R.string.postcard_action_repost),
            active = isReposted,
            toggleable = true,
            activeColor = MaterialTheme.semanticColors.repostAccent,
            onClick = { callbacks.onRepost(post) },
            iconAnimation = PostStatIconAnimation.Spin,
            animateUserDelta = animateRepostTap,
        )
        return
    }
    // Keyed by post.id so a recycled cell rebound to a different post resets the
    // sheet to closed rather than leaking the prior post's open state.
    var open by remember(post.id) { mutableStateOf(false) }
    PostStat(
        name = NubecitaIconName.Repeat,
        count = post.stats.repostCount.toLong(),
        // Tap opens the sheet (an "options" button); long-press is the
        // instant toggle. Not toggleable — the primary tap action is "open".
        accessibilityLabel = stringResource(R.string.postcard_action_repost_options),
        active = isReposted,
        activeColor = MaterialTheme.semanticColors.repostAccent,
        onClick = { open = true },
        onLongClick = { callbacks.onRepost(post) },
        onLongClickLabel = repostLabel,
        iconAnimation = PostStatIconAnimation.Spin,
        animateUserDelta = animateRepostTap,
    )
    if (open) {
        PostRepostSheet(
            isReposted = isReposted,
            onDismiss = { open = false },
            onAction = { action ->
                when (action) {
                    PostRepostAction.Repost -> callbacks.onRepost(post)
                    PostRepostAction.Quote -> onQuote(post)
                }
            },
        )
    }
}

/**
 * 5th action-row affordance — an icon-button that opens the post overflow
 * [PostOverflowSheet]: grouped rows from [postOverflowGroups] (utility, thread,
 * then Delete on your own post or Mute / Block / Report on anyone else's).
 *
 * **Lazy by construction.** The sheet is composed only while open, so a closed
 * overflow adds no sheet state or row content to the 120 Hz scroll path
 * (pinned by `PostOverflowSheetLazinessTest`). The open state is hoisted to the
 * card ([rememberPostOverflowMenu]) so a right-click anywhere on the card can open
 * the same sheet; it is read only here, so opening or closing recomposes this
 * cell, not the card.
 */
@Composable
private fun PostOverflowAffordance(
    post: PostUi,
    menu: PostOverflowMenu,
    onAction: (PostOverflowAction) -> Unit,
) {
    PostStat(
        name = NubecitaIconName.MoreHoriz,
        count = null,
        accessibilityLabel = stringResource(R.string.postcard_action_more),
        onClick = { menu.expanded = true },
    )
    if (menu.expanded) {
        PostOverflowSheet(
            post = post,
            onDismiss = { menu.expanded = false },
            onAction = onAction,
        )
    }
}

/**
 * A post's overflow actions, open in one of two places: the bottom sheet the "…" button
 * opens ([expanded]), or the context menu a mouse right-click anywhere on the post opens
 * at the pointer ([contextMenuAt], drawn by [PostContextMenu]). Large-screen quality asks
 * for a context menu next to the item, not a sheet at the edge of the window.
 */
@Stable
internal class PostOverflowMenu {
    var expanded by mutableStateOf(false)

    /** Where the right-click that opened the context menu landed, in window coordinates; null while it is closed. */
    var contextMenuAt: Offset? by mutableStateOf(null)

    /**
     * On the post's outermost container: a right-click opens the context menu and does
     * not run the click under the pointer (thread, profile, image viewer, hashtag).
     * Built once per menu, so the modifier compares equal across recompositions and
     * its node is never updated while the card scrolls.
     */
    val secondaryClick: Modifier = Modifier.onSecondaryClickAt { contextMenuAt = it }
}

/**
 * A post with no overflow menu swallows a mouse right-click: it opens nothing and does not
 * run the click under the pointer. One instance for every card: nothing is allocated per
 * card or per recomposition, and it compares equal across recompositions, so its node is
 * never updated while the feed scrolls.
 */
internal val IgnoreSecondaryClick: Modifier = Modifier.onSecondaryClick {}

/**
 * The post's [PostOverflowMenu], or null when the host wired no `onOverflowAction`
 * (no "…" button, no menu, no state). The card then wears [IgnoreSecondaryClick], so a
 * right-click there is consumed and does nothing.
 */
@Composable
internal fun rememberPostOverflowMenu(
    postId: String,
    callbacks: PostCallbacks,
): PostOverflowMenu? = if (callbacks.onOverflowAction != null) remember(postId) { PostOverflowMenu() } else null

/** The two halves of [rememberPostKeyboardShortcuts]: both [Modifier] when inactive. */
@Immutable
private class PostKeyboardShortcuts(
    /** On the card's outer container: sees keys from the card and everything inside it. */
    val handler: Modifier,
    /** On the card's own clickable, so `j` / `k` can move focus back to it first. */
    val cardFocusTarget: Modifier,
)

private val NoPostKeyboardShortcuts = PostKeyboardShortcuts(Modifier, Modifier)

/**
 * Hardware keyboard shortcuts for whichever post holds focus (the card, or anything inside
 * it): `j` / `k` move focus to the next / previous post, `r` replies, `l` likes.
 *
 * On the card, so every surface that shows posts (feed, profile, thread, search) gets them
 * with no host wiring. Handled in `onKeyEvent`: the key bubbles up from the focused element,
 * and a focused text field would have consumed it first. Inactive (both halves [Modifier])
 * unless the shell reports a hardware keyboard, so a phone's feed composes nothing extra.
 *
 * `j` / `k` first move focus from any inner element (avatar, link, action pill) back to the
 * card, then step spatially (Down / Up) from the card's bounds, which reaches the adjacent
 * card's clickable, or a focusable row between cards. A lazy list composes the target and
 * scrolls it into view as focus moves.
 */
@Composable
private fun rememberPostKeyboardShortcuts(
    post: PostUi,
    callbacks: PostCallbacks,
): PostKeyboardShortcuts {
    // The shell provides anchors only with a hardware keyboard; a static local, so cards are
    // not recomposed by every configuration change the way a LocalConfiguration read would.
    if (LocalKeyboardFocusAnchors.current == null) return NoPostKeyboardShortcuts
    val focusManager = LocalFocusManager.current
    val currentPost by rememberUpdatedState(post)
    val currentCallbacks by rememberUpdatedState(callbacks)
    return remember(focusManager) {
        val cardFocus = FocusRequester()

        fun step(direction: FocusDirection): Boolean {
            cardFocus.requestFocus()
            return focusManager.moveFocus(direction)
        }
        PostKeyboardShortcuts(
            handler =
                Modifier.onKeyEvent { event ->
                    val target = currentPost
                    when {
                        event.isPlainPress(Key.J) -> step(FocusDirection.Down)
                        event.isPlainPress(Key.K) -> step(FocusDirection.Up)
                        event.isPlainPress(Key.R) && target.viewer.canViewerReply -> {
                            currentCallbacks.onReply(target)
                            true
                        }
                        event.isPlainPress(Key.L) -> {
                            currentCallbacks.onLike(target)
                            true
                        }
                        else -> false
                    }
                },
            cardFocusTarget = Modifier.focusRequester(cardFocus),
        )
    }
}

// ---------------------------------------------------------------------------
// Previews — exercise every visual branch PostCard supports. These are
// compositional smoke tests; they do not fetch network resources (the
// rememberBlueskyAnnotatedString helper noops without facets).
// ---------------------------------------------------------------------------

private fun previewAuthor(): AuthorUi =
    AuthorUi(
        did = "did:plc:fakedid000000000000000",
        handle = "alice.bsky.social",
        displayName = "Alice Chen",
        avatarUrl = null,
    )

private fun previewPost(
    text: String = "The thing about building a Bluesky client in 2026 is you realize how much of the web we gave up trying to fix.",
    facets: kotlinx.collections.immutable.ImmutableList<Facet> = persistentListOf(),
    embed: EmbedUi = EmbedUi.Empty,
    stats: PostStatsUi = PostStatsUi(replyCount = 12, repostCount = 4, likeCount = 86),
    viewer: ViewerStateUi = ViewerStateUi(isLikedByViewer = true),
    repostedBy: String? = null,
): PostUi =
    PostUi(
        id = "preview",
        cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
        author = previewAuthor(),
        createdAt = Clock.System.now() - 3.minutes,
        text = text,
        facets = facets,
        embed = embed,
        stats = stats,
        viewer = viewer,
        repostedBy = repostedBy,
    )

@Preview(name = "PostCard — empty body, no embed", showBackground = true)
@Composable
private fun PostCardEmptyBodyPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    text = "",
                    stats = PostStatsUi(),
                    viewer = ViewerStateUi(),
                ),
        )
    }
}

@Preview(name = "PostCard — typical post", showBackground = true)
@Composable
private fun PostCardTypicalPreview() {
    NubecitaTheme {
        PostCard(post = previewPost())
    }
}

@Preview(name = "PostCard — with body match highlight", showBackground = true)
@Composable
private fun PostCardWithBodyMatchPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    text = "Kotlin is great. We use Kotlin every day at this Bluesky client.",
                ),
            bodyMatch = "kotlin",
        )
    }
}

@Preview(name = "PostCard — with single image", showBackground = true)
@Composable
private fun PostCardWithImagePreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    embed =
                        EmbedUi.Images(
                            items =
                                persistentListOf(
                                    ImageUi(
                                        fullsizeUrl = "https://example.com/preview.jpg",
                                        thumbUrl = "https://example.com/preview.jpg",
                                        altText = "Preview image",
                                        aspectRatio = 1.5f,
                                    ),
                                ),
                        ),
                ),
        )
    }
}

@Preview(name = "PostCard — with external link card", showBackground = true)
@Composable
private fun PostCardWithExternalEmbedPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    embed =
                        EmbedUi.External(
                            uri = "https://www.theverge.com/tech/elon-altman-court-battle",
                            domain = "theverge.com",
                            title = "Elon Musk and Sam Altman's court battle over the future of OpenAI",
                            description = "The billionaire battle goes to court.",
                            thumbUrl = "https://example.com/preview-external-thumb.jpg",
                        ),
                ),
        )
    }
}

@Preview(name = "PostCard — with quoted post (text-only quote)", showBackground = true)
@Composable
private fun PostCardWithQuotedPostPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    embed =
                        EmbedUi.Record(
                            quotedPost =
                                QuotedPostUi(
                                    uri = "at://did:plc:quoted/app.bsky.feed.post/q",
                                    cid = "bafyreifakequotedcid000000000000000000000000000",
                                    author =
                                        net.kikin.nubecita.data.models.AuthorUi(
                                            did = "did:plc:quoted",
                                            handle = "acyn.bsky.social",
                                            displayName = "Acyn",
                                            avatarUrl = null,
                                        ),
                                    createdAt = Clock.System.now() - 60.minutes,
                                    text =
                                        "Bluesky's quoted-post rendering needs to match the official " +
                                            "client — full text, single-line author, no action row, " +
                                            "embed dispatch including video.",
                                    facets = persistentListOf(),
                                    embed = QuotedEmbedUi.Empty,
                                ),
                        ),
                ),
        )
    }
}

@Preview(name = "PostCard — with quoted post unavailable", showBackground = true)
@Composable
private fun PostCardWithRecordUnavailablePreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    embed = EmbedUi.RecordUnavailable(EmbedUi.RecordUnavailable.Reason.NotFound),
                ),
        )
    }
}

@Preview(name = "PostCard — with recordWithMedia (resolved + Images)", showBackground = true)
@Composable
private fun PostCardWithRecordWithMediaImagesPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    embed =
                        EmbedUi.RecordWithMedia(
                            record =
                                EmbedUi.Record(
                                    quotedPost =
                                        QuotedPostUi(
                                            uri = "at://did:plc:quoted/app.bsky.feed.post/q",
                                            cid = "bafyreifakequotedcid000000000000000000000000000",
                                            author =
                                                AuthorUi(
                                                    did = "did:plc:quoted",
                                                    handle = "acyn.bsky.social",
                                                    displayName = "Acyn",
                                                    avatarUrl = null,
                                                ),
                                            createdAt = Clock.System.now() - 60.minutes,
                                            text =
                                                "Bluesky post being quoted by the parent — " +
                                                    "the parent's media renders above this card.",
                                            facets = persistentListOf(),
                                            embed = QuotedEmbedUi.Empty,
                                        ),
                                ),
                            media =
                                EmbedUi.Images(
                                    items =
                                        persistentListOf(
                                            ImageUi(
                                                fullsizeUrl = "https://example.com/preview.jpg",
                                                thumbUrl = "https://example.com/preview.jpg",
                                                altText = null,
                                                aspectRatio = 16f / 9f,
                                            ),
                                        ),
                                ),
                        ),
                ),
        )
    }
}

@Preview(name = "PostCard — with unsupported embed (something new)", showBackground = true)
@Composable
private fun PostCardUnsupportedEmbedPreview() {
    NubecitaTheme {
        PostCard(post = previewPost(embed = EmbedUi.Unsupported(typeUri = "app.bsky.embed.somethingNew")))
    }
}

@Preview(name = "PostCard — with video embed (slot stub)", showBackground = true)
@Composable
private fun PostCardWithVideoEmbedPreview() {
    NubecitaTheme {
        // `:designsystem` cannot import PostCardVideoEmbed (lives in
        // `:feature:feed:impl`), so the preview's slot renders a stub Box.
        // The runtime slot is supplied by FeedScreen.
        PostCard(
            post =
                previewPost(
                    embed =
                        EmbedUi.Video(
                            posterUrl = "https://example.com/preview-video.jpg",
                            playlistUrl = "https://video.bsky.app/preview/playlist.m3u8",
                            aspectRatio = 16f / 9f,
                            durationSeconds = null,
                            altText = null,
                        ),
                ),
            videoEmbedSlot = { _, _ ->
                androidx.compose.foundation.layout.Box(
                    modifier =
                        androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .padding(0.dp),
                )
            },
        )
    }
}

@Preview(name = "PostCard — reposted by Alice Chen", showBackground = true)
@Composable
private fun PostCardRepostedByPreview() {
    NubecitaTheme {
        PostCard(post = previewPost(repostedBy = "Alice Chen"))
    }
}

@Preview(name = "PostCard — with mention + link facets", showBackground = true)
@Composable
private fun PostCardWithFacetsPreview() {
    NubecitaTheme {
        // "Hello @alice.bsky.social, check out https://nubecita.app — built on @bluesky"
        // Two facets: one mention near the start, one link in the middle. Byte ranges
        // are computed against UTF-8; for ASCII text the byte and char offsets line up.
        val text = "Hello @alice.bsky.social, check out https://nubecita.app"
        val mention =
            Facet(
                features = listOf(FacetMention(did = Did("did:plc:fakedid000000000000000"))),
                index = FacetByteSlice(byteStart = 6, byteEnd = 24),
            )
        val link =
            Facet(
                features = listOf(FacetLink(uri = Uri("https://nubecita.app"))),
                index = FacetByteSlice(byteStart = 36, byteEnd = 56),
            )
        PostCard(
            post = previewPost(text = text, facets = persistentListOf(mention, link)),
        )
    }
}

// Like × repost permutation matrix for the action row. Counts are
// pinned per cell so the like / repost count diff between the
// neutral / liked / reposted / both branches is visible at a glance
// in the IDE preview pane.

@Preview(name = "PostCard — viewer neutral", showBackground = true)
@Composable
private fun PostCardViewerNeutralPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    stats = PostStatsUi(replyCount = 12, repostCount = 4, likeCount = 86),
                    viewer = ViewerStateUi(isLikedByViewer = false, isRepostedByViewer = false),
                ),
        )
    }
}

@Preview(name = "PostCard — viewer liked", showBackground = true)
@Composable
private fun PostCardViewerLikedPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    stats = PostStatsUi(replyCount = 12, repostCount = 4, likeCount = 87),
                    viewer = ViewerStateUi(isLikedByViewer = true, isRepostedByViewer = false),
                ),
        )
    }
}

@Preview(name = "PostCard — viewer reposted", showBackground = true)
@Composable
private fun PostCardViewerRepostedPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    stats = PostStatsUi(replyCount = 12, repostCount = 5, likeCount = 86),
                    viewer = ViewerStateUi(isLikedByViewer = false, isRepostedByViewer = true),
                ),
        )
    }
}

@Preview(name = "PostCard — viewer liked + reposted", showBackground = true)
@Composable
private fun PostCardViewerLikedAndRepostedPreview() {
    NubecitaTheme {
        PostCard(
            post =
                previewPost(
                    stats = PostStatsUi(replyCount = 12, repostCount = 5, likeCount = 87),
                    viewer = ViewerStateUi(isLikedByViewer = true, isRepostedByViewer = true),
                ),
        )
    }
}
