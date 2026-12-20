package net.kikin.nubecita.designsystem.component

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.isLiveAt
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * What a tap on [author]'s avatar does: `true` opens the live card, `false`
 * opens the profile. The card needs both a screen that wired
 * [PostCallbacks.onLiveAvatarTap] and a status that has not ended by [now].
 *
 * A post can sit in a list long after it was fetched, so the mark drawn when
 * the row appeared is not proof the author is still live. Asking again at tap
 * time is what keeps an ended stream from opening a card about it.
 */
internal fun avatarTapOpensLiveCard(
    author: AuthorUi,
    now: Instant,
    callbacks: PostCallbacks,
): Boolean = callbacks.onLiveAvatarTap != null && author.isLiveAt(now)

/** Routes an avatar tap by [avatarTapOpensLiveCard], checked against the clock at the tap. */
internal fun PostCallbacks.avatarTap(
    author: AuthorUi,
    now: Instant = Clock.System.now(),
) {
    val openLiveCard = onLiveAvatarTap
    if (openLiveCard != null && author.isLiveAt(now)) openLiveCard(author) else onAuthorTap(author)
}

/**
 * A focus ring around a live avatar sits outside the burst, not across it: the
 * burst's reach, the 2dp stroke, and 1dp of clear space at the lobe tips. The
 * usual 2dp of clear space would put the ring 1.3dp from the author's name,
 * which starts 12dp from the avatar; this leaves 2.3dp. Public for the profile's
 * avatar, whose name sits the same 12dp below the picture.
 */
val LiveAvatarFocusRingOutset: Dp = LiveBurstPeakOutset + 3.dp
