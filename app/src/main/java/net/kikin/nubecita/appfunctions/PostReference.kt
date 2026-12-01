package net.kikin.nubecita.appfunctions

/**
 * Reads the two ways a caller can name a Bluesky post — its `bsky.app` link or
 * its AT URI — into one AT URI.
 *
 * An agent usually holds the web link, which names the author by handle, so the
 * AT URI this produces may carry a handle where a DID normally sits
 * ([hasDidAuthority] tells the two apart). The grammar is deliberately the one
 * the composer's paste-a-link detection accepts, anchored to the whole string.
 */
internal object PostReference {
    private const val MAX_LENGTH = 2_048

    // A DID (`did:plc:…`, `did:web:…`) or a handle (`alice.bsky.social`).
    private const val AUTHORITY = "did:[a-z]+:[A-Za-z0-9._:%-]+|[A-Za-z0-9][A-Za-z0-9.-]*"
    private const val RKEY = "[A-Za-z0-9._~:-]+"

    private val WEB =
        Regex("""https?://(?:www\.)?bsky\.app/profile/($AUTHORITY)/post/($RKEY)/?(?:[?#]\S*)?""")
    private val AT = Regex("""at://(?:$AUTHORITY)/app\.bsky\.feed\.post/$RKEY""")

    /** The AT URI [reference] names, or null when it is neither a post link nor a post AT URI. */
    fun toAtUriOrNull(reference: String): String? {
        val trimmed = reference.trim()
        if (trimmed.length > MAX_LENGTH) return null
        if (AT.matches(trimmed)) return trimmed
        val web = WEB.matchEntire(trimmed) ?: return null
        return "at://${web.groupValues[1]}/app.bsky.feed.post/${web.groupValues[2]}"
    }

    /**
     * Whether [value] is a post's canonical AT URI, naming its author by DID —
     * the id the rest of the app knows a post by. Doesn't check that the post exists.
     */
    fun isCanonicalPostAtUri(value: String): Boolean = value.length <= MAX_LENGTH && hasDidAuthority(value) && AT.matches(value)

    /** Whether [atUri] names its author by DID, the only form `app.bsky.feed.getPosts` resolves. */
    fun hasDidAuthority(atUri: String): Boolean = atUri.startsWith("at://did:")
}
