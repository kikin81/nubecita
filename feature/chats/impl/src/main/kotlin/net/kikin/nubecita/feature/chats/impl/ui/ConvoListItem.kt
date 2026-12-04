package net.kikin.nubecita.feature.chats.impl.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.core.common.time.rememberChatRelativeTimeText
import net.kikin.nubecita.designsystem.component.GroupAvatarTile
import net.kikin.nubecita.designsystem.component.NubecitaAvatar
import net.kikin.nubecita.designsystem.component.avatarFallbackFor
import net.kikin.nubecita.designsystem.input.onSecondaryClick
import net.kikin.nubecita.feature.chats.impl.ConvoRowUi
import net.kikin.nubecita.feature.chats.impl.R
import net.kikin.nubecita.feature.chats.impl.data.DELETED_MESSAGE_SNIPPET

/**
 * Material 3 Expressive segmented convo list row.
 *
 * Rendered via [SegmentedListItem] — the dedicated grouped-list
 * composable that ships with `compose-material3:1.5.0-alpha19+`.
 * Position-aware corner shaping comes from
 * [ListItemDefaults.segmentedShapes]: the first row in a section gets
 * top-rounded corners, middle rows are square, the last row gets
 * bottom-rounded corners, a single row is fully rounded. The container
 * tone comes from [ListItemDefaults.segmentedColors] — a tonally-
 * distinct surface so the group reads as one rounded card.
 *
 * [onClick] / [onLongClick] are resolved by the caller per interaction
 * mode: out of selection mode a tap opens the thread (→ `Chat(did)` push)
 * and a long-press enters selection mode; in selection mode a tap toggles
 * this row's membership. [selected] drives the M3 selected container tone
 * + `selected` semantics — it reflects either the tablet open-thread row
 * or this row's multi-select membership, decided by the caller.
 *
 * Snippet rendering rules (see [SubtitleText]):
 * - `lastMessageSnippet == null` → em-dash.
 * - `lastMessageSnippet == DELETED_MESSAGE_SNIPPET` → italicized
 *   localized "Message deleted" string.
 * - `lastMessageFromViewer == true` → prefix with localized "You: ".
 * - `lastMessageIsAttachment == true` → italicized localized "Sent
 *   an attachment" placeholder (attachment-only is a V2 mapper case
 *   the current schema doesn't reach).
 *
 * @param index 0-based position of this row within its grouped section.
 * @param count Total number of rows in the grouped section. Pair with
 *   [index] so the framework's `segmentedShapes` helper picks the right
 *   first/middle/last/single corner profile.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConvoListItem(
    item: ConvoRowUi,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    // Request-row actions. Null on the Chats segment, where a conversation has
    // nothing to accept — passing them is what turns a row into a request row.
    onAccept: (() -> Unit)? = null,
    onDecline: (() -> Unit)? = null,
    acceptInFlight: Boolean = false,
) {
    // Long-press a11y action label — describes the gesture's effect ("enter
    // selection"), surfaced to TalkBack via SegmentedListItem.onLongClickLabel.
    val selectLabel = stringResource(R.string.chats_action_select)
    SegmentedListItem(
        // The single-selection overload (vs the plain onClick one): passing
        // [selected] makes the framework drive BOTH the selected container tone
        // and the accessibility semantics (`selected` + RadioButton role), so
        // TalkBack announces an open / multi-selected row as selected. A manual
        // containerColor swap would paint the right pixels but leave the row
        // semantically unselected. The same overload also natively carries
        // [onLongClick] — no combinedClickable retrofit needed for the
        // long-press-to-select gesture.
        selected = selected,
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = selectLabel,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        // segmentedColors() leaves the resting containerColor transparent —
        // press / ripple is the only feedback. Force surfaceContainer so the
        // rows actually look grouped against the Scaffold's `surface` background.
        // Tone choice per Material 3 Expressive's tone-based-surface guidance
        // (m3.material.io/blog/tone-based-surface-color-m3): surfaceContainer
        // is the canonical "list section" tier — one step up from `surface`.
        //
        // selectedContainerColor lifts the open thread (tablet list-detail) to
        // secondaryContainer — the M3 selected-item tone — so it reads as picked
        // against the surrounding rows. [selected] is always false on phones,
        // where the list isn't visible beside a thread.
        colors =
            ListItemDefaults.segmentedColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
        leadingContent = { Avatar(item = item) },
        supportingContent = {
            // Actions live under the snippet rather than in trailingContent so the
            // row keeps its timestamp / unread meta, and so two buttons are not
            // squeezed into a slot sized for a short label on a phone.
            if (item.isRequest && onAccept != null && onDecline != null) {
                Column {
                    SubtitleText(item = item)
                    RequestRowActions(
                        item = item,
                        inFlight = acceptInFlight,
                        onAccept = onAccept,
                        onDecline = onDecline,
                    )
                }
            } else {
                SubtitleText(item = item)
            }
        },
        trailingContent = { TrailingMeta(item = item) },
        // Stable tag for the screengrab marketing journey to tap into a DM
        // thread; every row shares it, the journey taps the first match.
        // A right-click has no menu to open here (long-press selects the row rather
        // than showing one), so it is swallowed: without this, `clickable` answers
        // the secondary button too and a right-click opened the conversation.
        modifier = modifier.testTag("chat_convo_item").onSecondaryClick {},
    ) {
        // Trailing `content` lambda is the headline slot — same convention as
        // ListItem / SegmentedListItem in compose-material3 alpha19. The named
        // slots above are for the surrounding leading/supporting/trailing
        // content; the row's primary line lives here.
        HeadlineText(item = item)
    }
}

@Composable
private fun Avatar(
    item: ConvoRowUi,
    modifier: Modifier = Modifier,
) {
    when (item) {
        is ConvoRowUi.Direct ->
            NubecitaAvatar(
                model = item.avatarUrl,
                contentDescription = null,
                modifier = modifier,
                size = 48.dp,
                // The neutral placeholder: a coloured initial would be drawn from
                // the "missing.invalid" handle, which identifies nobody.
                fallback =
                    if (item.isDeletedAccount) {
                        null
                    } else {
                        avatarFallbackFor(
                            did = item.otherUserDid,
                            handle = item.otherUserHandle,
                            displayName = item.displayName,
                        )
                    },
            )
        is ConvoRowUi.Group ->
            // GroupAvatarTile, not AvatarGroup: the facepile's width grows with
            // member count, so every row indented its text differently and a wide
            // group starved the supporting slot badly enough to clip an action
            // button out of existence (nubecita-mpgs). The tile is a fixed square,
            // matching the direct row's avatar, so the remaining width is the same
            // on every row.
            GroupAvatarTile(
                members = item.members,
                // The headline carries the group name; avoid double-announcing it.
                contentDescription = null,
                modifier = modifier,
            )
    }
}

@Composable
private fun HeadlineText(item: ConvoRowUi) {
    // titleMedium (16sp Medium 500) — Material 3 Expressive's recommended emphasis
    // for the primary identifier in a list row. One token bigger + heavier than the
    // standard SegmentedListItem headline default (bodyLarge, 16sp Regular) so the
    // contact name reads as the dominant element, matching the GChat / Google Messages
    // visual rhythm without overshooting into titleLarge territory.
    //
    // Unread rows bump to Bold (700) — the standard chat-inbox "unread = bold"
    // affordance. Muted convos are NOT excluded here: the in-row treatment still
    // reflects unread; only the bottom-nav badge aggregate excludes muted.
    Text(
        text = convoTitle(item),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (item.unreadCount > 0) FontWeight.Bold else null,
        // Dimmed with onSurfaceVariant rather than `outline`, which fails AA for text.
        color = if (item.isDeletedAccountRow()) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The name a conversation goes by, for both the headline and its accessibility labels. */
@Composable
private fun convoTitle(item: ConvoRowUi): String =
    when (item) {
        is ConvoRowUi.Direct ->
            if (item.isDeletedAccount) {
                stringResource(R.string.chats_deleted_account)
            } else {
                item.displayName ?: item.otherUserHandle
            }
        is ConvoRowUi.Group -> item.name
    }

private fun ConvoRowUi.isDeletedAccountRow(): Boolean = this is ConvoRowUi.Direct && isDeletedAccount

@Composable
private fun SubtitleText(item: ConvoRowUi) {
    val snippet = item.lastMessageSnippet
    val (text, italic) =
        when {
            snippet == null -> "—" to false
            snippet == DELETED_MESSAGE_SNIPPET && item.isDeletedAccountRow() ->
                stringResource(R.string.chats_row_conversation_deleted) to true
            snippet == DELETED_MESSAGE_SNIPPET -> stringResource(R.string.chats_row_deleted_placeholder) to true
            item.lastMessageIsAttachment -> stringResource(R.string.chats_row_attachment_placeholder) to true
            item.lastMessageFromViewer -> stringResource(R.string.chats_row_you_prefix, snippet) to false
            else -> snippet to false
        }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun TrailingMeta(item: ConvoRowUi) {
    // Relative timestamp on top, unread-count badge beneath. End-aligned so
    // both hug the row's trailing edge. The badge appears only when unread; a
    // muted convo still shows it (only the bottom-nav aggregate drops muted).
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TrailingTimestamp(item = item)
        if (item.unreadCount > 0) {
            UnreadBadge(count = item.unreadCount)
        }
    }
}

@Composable
private fun UnreadBadge(count: Int) {
    // Visual caps at 99+ (badge real estate); the a11y string uses the true
    // count via the plurals resource so TalkBack reads "5 unread messages".
    val description = pluralStringResource(R.plurals.chats_unread_messages, count, count)
    Badge(
        modifier =
            Modifier
                .padding(top = 2.dp)
                .clearAndSetSemantics { contentDescription = description },
    ) {
        Text(text = if (count > 99) "99+" else count.toString())
    }
}

@Composable
private fun TrailingTimestamp(item: ConvoRowUi) {
    // Null sentAt = the convo has no messages yet (listConvos surfaces brand-new
    // conversations before any send). Match the legacy empty-string output for
    // that case so the trailing slot remains empty rather than rendering a stale
    // value — the SubtitleText already shows an em-dash to communicate "no
    // messages".
    val sentAt = item.sentAt ?: return
    val label by rememberChatRelativeTimeText(then = sentAt)
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

/**
 * Per-row Accept / Decline for a pending request, so accepting one no longer
 * requires long-pressing into multi-select first — which is what made the
 * existing accept action undiscoverable.
 *
 * Shape mirrors the group-join [JoinRequestRow] already in this module: decline
 * as a low-emphasis text button, accept as the filled-tonal affirmative, and
 * both disabled while the accept call is outstanding.
 */
@Composable
private fun acceptLabel(who: String): String = stringResource(R.string.chats_row_accept_a11y, who)

@Composable
private fun declineLabel(who: String): String = stringResource(R.string.chats_row_decline_a11y, who)

@Composable
private fun RequestRowActions(
    item: ConvoRowUi,
    inFlight: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Name the conversation in each action's label: a screen reader moving
    // through the list would otherwise hear "Accept, Decline" repeated with no
    // way to tell which request is which.
    val who = convoTitle(item)
    Row(
        modifier = modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Set the CLICK ACTION label, not contentDescription: these buttons
        // already have visible text, and a contentDescription would replace their
        // accessible name rather than describe the action. Naming the conversation
        // in the action label is what lets a screen reader moving down the list
        // tell one "Accept" from the next.
        val declineDesc = declineLabel(who)
        val acceptDesc = acceptLabel(who)
        TextButton(
            onClick = onDecline,
            enabled = !inFlight,
            modifier = Modifier.semantics { onClick(label = declineDesc) { false } },
        ) {
            Text(stringResource(R.string.chats_action_decline))
        }
        FilledTonalButton(
            onClick = onAccept,
            enabled = !inFlight,
            modifier = Modifier.semantics { onClick(label = acceptDesc) { false } },
        ) {
            if (inFlight) {
                // nubecita-allow-raw-progress: in-button micro-spinner, matching JoinRequestRow
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(stringResource(R.string.chats_action_accept))
            }
        }
    }
}
