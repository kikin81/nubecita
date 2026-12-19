package net.kikin.nubecita.feature.composer.impl

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import net.kikin.nubecita.feature.composer.impl.state.FIRST_POST_ID

/**
 * The text fields of a fixture's posts, as `ComposerScreenContent` looks them
 * up: each post id paired with its text. A post not listed gets an empty field.
 * Stands in for `ComposerViewModel.textFieldState(postId)`.
 */
@Composable
internal fun rememberFixtureFields(vararg texts: Pair<String, String>): (postId: String) -> TextFieldState =
    remember {
        val fields = texts.associate { (postId, text) -> postId to TextFieldState(initialText = text) }.toMutableMap()
        val lookup: (String) -> TextFieldState = { postId -> fields.getOrPut(postId) { TextFieldState() } }
        lookup
    }

/** The single post's field, holding [text]. */
@Composable
internal fun rememberFixtureField(text: String = ""): (postId: String) -> TextFieldState = rememberFixtureFields(FIRST_POST_ID to text)
