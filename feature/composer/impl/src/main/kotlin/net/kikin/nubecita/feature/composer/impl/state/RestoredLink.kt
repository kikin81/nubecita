package net.kikin.nubecita.feature.composer.impl.state

/**
 * The link a draft was saved with.
 *
 * @property uri Exactly as saved. It is what goes back into the draft.
 * @property isGif The URL is a GIF the feed would recognise: it is shown as a
 *   GIF straight from [uri], with no link-preview request.
 */
internal data class RestoredLink(
    val uri: String,
    val isGif: Boolean,
)
