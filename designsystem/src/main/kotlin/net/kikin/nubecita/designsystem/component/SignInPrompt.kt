package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import net.kikin.nubecita.designsystem.spacing

/**
 * Which part of the app a guest tried to reach. Picks the icon, title and
 * body line of a [SignInPrompt].
 */
enum class SignInPromptVariant {
    Notifications,
    Chats,
    You,
    PostSearch,
    Hashtag,
    Videos,
    SignedInOnlyAuthor,
    Generic,
}

/** Test tags for [SignInPrompt]. */
object SignInPromptTestTags {
    const val ROOT = "sign_in_prompt"
    const val SIGN_IN = "sign_in_prompt_sign_in"
    const val CREATE_ACCOUNT = "sign_in_prompt_create_account"
}

/**
 * Shown to a guest (someone browsing Bluesky without an account) in place of
 * a screen or section that needs one: a decorative icon, a title, one body
 * line, then a filled "Sign in" and an outlined "Create account" button.
 *
 * Fills the space it is given and centers its content; scrolls vertically
 * when that space is too short (a landscape phone). It paints no background
 * and handles no window insets — callers place it inside their own
 * `Scaffold` or pane.
 *
 * @param variant The surface the guest tried to reach.
 * @param onSignIn Called when the guest taps "Sign in".
 * @param onCreateAccount Called when the guest taps "Create account".
 */
@Composable
fun SignInPrompt(
    variant: SignInPromptVariant,
    onSignIn: () -> Unit,
    onCreateAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SignInPromptLayout(
        variant = variant,
        onSignIn = onSignIn,
        onCreateAccount = onCreateAccount,
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
    )
}

/**
 * [SignInPrompt] for a section inside a scrolling list (a profile header, a
 * search summary section): the same content at its natural height, with no
 * scrolling of its own, so it can sit in a `LazyColumn` item.
 */
@Composable
fun InlineSignInPrompt(
    variant: SignInPromptVariant,
    onSignIn: () -> Unit,
    onCreateAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SignInPromptLayout(
        variant = variant,
        onSignIn = onSignIn,
        onCreateAccount = onCreateAccount,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun SignInPromptLayout(
    variant: SignInPromptVariant,
    onSignIn: () -> Unit,
    onCreateAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = variant.content()
    Column(
        modifier =
            modifier
                .testTag(SignInPromptTestTags.ROOT)
                .padding(
                    horizontal = MaterialTheme.spacing.s6,
                    vertical = MaterialTheme.spacing.s8,
                ),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.s3, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        NubecitaIcon(
            name = content.icon,
            // Decorative — the title below is the accessible label.
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            opticalSize = ICON_SIZE,
        )
        Text(
            text = stringResource(content.title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(content.body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        // Extra room between the copy and the actions, on top of the column's spacing.
        Spacer(Modifier.height(MaterialTheme.spacing.s3))
        NubecitaPrimaryButton(
            onClick = onSignIn,
            text = stringResource(R.string.sign_in_prompt_sign_in),
            modifier =
                Modifier
                    .widthIn(max = BUTTON_MAX_WIDTH)
                    .fillMaxWidth()
                    .testTag(SignInPromptTestTags.SIGN_IN),
        )
        OutlinedButton(
            onClick = onCreateAccount,
            modifier =
                Modifier
                    .widthIn(max = BUTTON_MAX_WIDTH)
                    .fillMaxWidth()
                    .testTag(SignInPromptTestTags.CREATE_ACCOUNT),
        ) {
            Text(
                text = stringResource(R.string.sign_in_prompt_create_account),
                textAlign = TextAlign.Center,
            )
        }
    }
}

private class SignInPromptContent(
    val icon: NubecitaIconName,
    @StringRes val title: Int,
    @StringRes val body: Int,
)

private fun SignInPromptVariant.content(): SignInPromptContent =
    when (this) {
        SignInPromptVariant.Notifications ->
            SignInPromptContent(
                icon = NubecitaIconName.Notifications,
                title = R.string.sign_in_prompt_notifications_title,
                body = R.string.sign_in_prompt_notifications_body,
            )
        SignInPromptVariant.Chats ->
            SignInPromptContent(
                icon = NubecitaIconName.ChatBubble,
                title = R.string.sign_in_prompt_chats_title,
                body = R.string.sign_in_prompt_chats_body,
            )
        SignInPromptVariant.You ->
            SignInPromptContent(
                icon = NubecitaIconName.Person,
                title = R.string.sign_in_prompt_you_title,
                body = R.string.sign_in_prompt_you_body,
            )
        SignInPromptVariant.PostSearch ->
            SignInPromptContent(
                icon = NubecitaIconName.Search,
                title = R.string.sign_in_prompt_post_search_title,
                body = R.string.sign_in_prompt_post_search_body,
            )
        // The subset icon font has no tag / hashtag glyph; hashtag pages come
        // from post search, so the search glyph reads right.
        SignInPromptVariant.Hashtag ->
            SignInPromptContent(
                icon = NubecitaIconName.Search,
                title = R.string.sign_in_prompt_hashtag_title,
                body = R.string.sign_in_prompt_hashtag_body,
            )
        SignInPromptVariant.Videos ->
            SignInPromptContent(
                icon = NubecitaIconName.Theaters,
                title = R.string.sign_in_prompt_videos_title,
                body = R.string.sign_in_prompt_videos_body,
            )
        SignInPromptVariant.SignedInOnlyAuthor ->
            SignInPromptContent(
                icon = NubecitaIconName.LockPerson,
                title = R.string.sign_in_prompt_signed_in_only_author_title,
                body = R.string.sign_in_prompt_signed_in_only_author_body,
            )
        SignInPromptVariant.Generic ->
            SignInPromptContent(
                icon = NubecitaIconName.LockPerson,
                title = R.string.sign_in_prompt_generic_title,
                body = R.string.sign_in_prompt_generic_body,
            )
    }

private val ICON_SIZE = 56.dp
private val BUTTON_MAX_WIDTH = 320.dp

@Preview(name = "SignInPrompt notifications — light", showBackground = true)
@Preview(
    name = "SignInPrompt notifications — dark",
    showBackground = true,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptNotificationsPreview() {
    NubecitaCanvasPreviewTheme {
        SignInPrompt(
            variant = SignInPromptVariant.Notifications,
            onSignIn = {},
            onCreateAccount = {},
        )
    }
}
