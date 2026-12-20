package net.kikin.nubecita.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.core.common.avatar.avatarHueFor
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.semanticColors

/**
 * Identity fallback for an avatarless person: a deterministic hue disc with the
 * person's initial. Built by [avatarFallbackFor]; rendered by [NubecitaAvatar]
 * when [NubecitaAvatar]'s model is null.
 */
@Immutable
data class AvatarFallback(
    val hue: Int,
    val initial: Char?,
)

/**
 * Build the [AvatarFallback] for a person — hue from did+handle, initial from
 * the first letter-or-digit of [displayName] (falling back to [handle] when
 * the display name is null/blank), uppercased. The primitive overload is the
 * single owner of this logic; every avatar surface (AuthorUi or ActorUi) routes
 * through it instead of re-deriving the hue/initial inline.
 */
fun avatarFallbackFor(
    did: String,
    handle: String,
    displayName: String?,
): AvatarFallback =
    AvatarFallback(
        hue = avatarHueFor(did, handle),
        initial =
            (displayName?.takeIf { it.isNotBlank() } ?: handle)
                .firstOrNull { it.isLetterOrDigit() }
                ?.uppercaseChar(),
    )

/** [AuthorUi] convenience overload — delegates to the primitive [avatarFallbackFor]. */
fun avatarFallbackFor(member: AuthorUi): AvatarFallback = avatarFallbackFor(did = member.did, handle = member.handle, displayName = member.displayName)

/**
 * Circular avatar primitive. Renders [model] (anything Coil resolves) cropped to
 * a circle. When [model] is null and [fallback] is non-null, renders the hue
 * disc + initial instead of the flat placeholder — the single owner of the
 * avatarless fallback used across chats, profile, settings, and AvatarGroup.
 *
 * [live] draws the live mark: a static burst in the live colour around the
 * picture, with a thin ring of [liveGapColor] between the two, and a compact
 * [LiveBadge] over the burst's bottom lobe that says what the burst means.
 * Pass the colour of the surface the avatar sits on as [liveGapColor];
 * unspecified means `surface`, the screen canvas every post list is drawn on.
 * Neither takes part in layout. The burst reaches [LiveBurstPeakOutset] past
 * the avatar and the badge [LiveBadgeCompactOutlineWidth] further below it; in
 * Spanish and Portuguese the badge is also a little wider than a 40dp picture.
 * The caller needs that much unclipped room around the avatar.
 */
@Composable
fun NubecitaAvatar(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = DEFAULT_AVATAR_SIZE,
    fallback: AvatarFallback? = null,
    initialTextStyle: TextStyle = MaterialTheme.typography.titleSmall,
    live: Boolean = false,
    liveGapColor: Color = Color.Unspecified,
) {
    if (!live) {
        AvatarPicture(model, contentDescription, fallback, initialTextStyle, modifier.size(size))
        return
    }
    // The live mark is drawn outside this node's bounds: the burst behind the
    // picture (see liveBurst), the badge in an unbounded overlay. So `live`
    // never changes the avatar's size or position.
    val gapColor = liveGapColor.takeOrElse { MaterialTheme.colorScheme.surface }
    Box(
        modifier =
            modifier.size(size).liveBurst(
                color = MaterialTheme.semanticColors.liveAccent,
                gapColor = gapColor,
            ),
    ) {
        AvatarPicture(model, contentDescription, fallback, initialTextStyle, Modifier.matchParentSize())
        LiveBadge(
            outlineColor = gapColor,
            size = LiveBadgeSize.Compact,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    // Wider than the picture in some languages, and taller at a
                    // large font size: it overflows sideways and grows upward.
                    .wrapContentSize(align = Alignment.BottomCenter, unbounded = true)
                    // The pill's own bottom edge lands on the tip of the bottom lobe.
                    .offset(y = LiveBurstPeakOutset + LiveBadgeCompactOutlineWidth),
        )
    }
}

/** The picture itself, clipped to a circle: [model], or the [fallback] disc when there is none. */
@Composable
private fun AvatarPicture(
    model: Any?,
    contentDescription: String?,
    fallback: AvatarFallback?,
    initialTextStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    if (model == null && fallback != null) {
        val hueColor = Color.hsv(fallback.hue.toFloat(), saturation = 0.5f, value = 0.55f)
        Box(
            // Carry contentDescription onto the fallback disc too, so a caller that
            // supplies one (image branch already forwards it) doesn't lose it when
            // the avatar is null.
            modifier =
                modifier
                    .clip(CircleShape)
                    .background(hueColor)
                    .then(
                        if (contentDescription != null) {
                            Modifier.semantics { this.contentDescription = contentDescription }
                        } else {
                            Modifier
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            fallback.initial?.let { initial ->
                Text(
                    text = initial.toString(),
                    color = if (hueColor.luminance() > 0.5f) Color.Black else Color.White,
                    style = initialTextStyle,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    } else {
        NubecitaAsyncImage(
            model = model,
            contentDescription = contentDescription,
            modifier = modifier.clip(CircleShape),
            contentScale = ContentScale.Crop,
        )
    }
}

// internal so AvatarGroup (same package) can reuse the default
internal val DEFAULT_AVATAR_SIZE = 40.dp

@Preview(name = "Avatar — placeholder", showBackground = true)
@Composable
private fun NubecitaAvatarPreview() {
    NubecitaTheme {
        NubecitaAvatar(model = null, contentDescription = null)
    }
}

@Preview(name = "Avatar — fallback", showBackground = true)
@Composable
private fun NubecitaAvatarFallbackPreview() {
    NubecitaTheme {
        NubecitaAvatar(model = null, contentDescription = null, fallback = AvatarFallback(hue = 47, initial = 'A'))
    }
}
