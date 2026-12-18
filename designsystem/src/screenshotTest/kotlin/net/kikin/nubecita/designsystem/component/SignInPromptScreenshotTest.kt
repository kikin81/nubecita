package net.kikin.nubecita.designsystem.component

import android.content.res.Configuration
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme

/**
 * Screenshot baselines for [SignInPrompt]: every [SignInPromptVariant] in
 * light and dark, on the `surface` canvas its callers place it on, at
 * widthDp = 400 / heightDp = 600 (a phone-ish pane). One es-419 case pins
 * the longest copy (post search) wrapping rather than truncating, and one
 * short landscape-height case pins the scrolling layout.
 */

@PreviewTest
@Preview(name = "sign-in-prompt-notifications-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-notifications-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptNotificationsScreenshot() {
    SignInPromptFixture(SignInPromptVariant.Notifications)
}

@PreviewTest
@Preview(name = "sign-in-prompt-chats-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-chats-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptChatsScreenshot() {
    SignInPromptFixture(SignInPromptVariant.Chats)
}

@PreviewTest
@Preview(name = "sign-in-prompt-you-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-you-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptYouScreenshot() {
    SignInPromptFixture(SignInPromptVariant.You)
}

@PreviewTest
@Preview(name = "sign-in-prompt-post-search-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-post-search-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptPostSearchScreenshot() {
    SignInPromptFixture(SignInPromptVariant.PostSearch)
}

@PreviewTest
@Preview(name = "sign-in-prompt-hashtag-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-hashtag-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptHashtagScreenshot() {
    SignInPromptFixture(SignInPromptVariant.Hashtag)
}

@PreviewTest
@Preview(name = "sign-in-prompt-videos-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-videos-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptVideosScreenshot() {
    SignInPromptFixture(SignInPromptVariant.Videos)
}

@PreviewTest
@Preview(name = "sign-in-prompt-signed-in-only-author-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-signed-in-only-author-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptSignedInOnlyAuthorScreenshot() {
    SignInPromptFixture(SignInPromptVariant.SignedInOnlyAuthor)
}

@PreviewTest
@Preview(name = "sign-in-prompt-generic-light", showBackground = true, widthDp = 400, heightDp = 600)
@Preview(
    name = "sign-in-prompt-generic-dark",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SignInPromptGenericScreenshot() {
    SignInPromptFixture(SignInPromptVariant.Generic)
}

@PreviewTest
@Preview(
    name = "sign-in-prompt-post-search-es-419",
    showBackground = true,
    widthDp = 400,
    heightDp = 600,
    locale = "b+es+419",
)
@Composable
private fun SignInPromptPostSearchEs419Screenshot() {
    SignInPromptFixture(SignInPromptVariant.PostSearch)
}

@PreviewTest
@Preview(name = "sign-in-prompt-post-search-short", showBackground = true, widthDp = 640, heightDp = 300)
@Composable
private fun SignInPromptPostSearchShortScreenshot() {
    SignInPromptFixture(SignInPromptVariant.PostSearch)
}

/** Inline, as a section in a scrolling list: natural height, inside a lazy column. */
@PreviewTest
@Preview(name = "inline-sign-in-prompt-signed-in-only-author", showBackground = true, widthDp = 400, heightDp = 700)
@Composable
private fun InlineSignInPromptScreenshot() {
    NubecitaCanvasPreviewTheme {
        LazyColumn {
            item { Text("Above", modifier = Modifier.padding(16.dp)) }
            item {
                InlineSignInPrompt(
                    variant = SignInPromptVariant.SignedInOnlyAuthor,
                    onSignIn = {},
                    onCreateAccount = {},
                )
            }
            item { Text("Below", modifier = Modifier.padding(16.dp)) }
        }
    }
}

@Composable
private fun SignInPromptFixture(variant: SignInPromptVariant) {
    NubecitaCanvasPreviewTheme {
        SignInPrompt(
            variant = variant,
            onSignIn = {},
            onCreateAccount = {},
        )
    }
}
