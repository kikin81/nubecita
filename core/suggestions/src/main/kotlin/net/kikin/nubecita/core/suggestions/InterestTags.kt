package net.kikin.nubecita.core.suggestions

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * The interest tags offered during new-account onboarding. Copied from
 * Bluesky's app (`social-app/src/lib/interests.ts`) so the topics header, the
 * saved `interestsPref` and Bluesky's servers agree. Not part of the protocol:
 * if Bluesky changes its list, this one drifts until updated.
 */
object InterestTags {
    val ALL: ImmutableList<String> =
        persistentListOf(
            "animals",
            "art",
            "books",
            "comedy",
            "comics",
            "culture",
            "dev",
            "education",
            "finance",
            "food",
            "gaming",
            "journalism",
            "movies",
            "music",
            "nature",
            "news",
            "pets",
            "photography",
            "politics",
            "science",
            "sports",
            "tech",
            "tv",
            "writers",
        )
}
