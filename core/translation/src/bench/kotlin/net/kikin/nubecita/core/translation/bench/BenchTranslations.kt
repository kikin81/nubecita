package net.kikin.nubecita.core.translation.bench

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A fixture set's canned translations: for each post text, what to show in
 * each reader language.
 *
 * Generated with the fixtures by `scripts/benchmark/bench_fixtures_to_wire.py`,
 * which refuses to write a table that misses a foreign-language post or a
 * capture language, so a lookup only comes back empty for a text that is not
 * one of the set's foreign-language posts.
 */
internal class BenchTranslations(
    private val byText: Map<String, Map<String, String>>,
) {
    /** [text] in [targetLanguage] (a bare BCP-47 subtag), or null if the table has none. */
    fun find(
        text: String,
        targetLanguage: String,
    ): String? = byText[text]?.get(targetLanguage)

    companion object {
        /** Reads `{ "<post text>": { "<language>": "<translation>" } }`. */
        fun parse(json: String): BenchTranslations =
            BenchTranslations(
                Json.parseToJsonElement(json).jsonObject.mapValues { (_, perLanguage) ->
                    perLanguage.jsonObject.mapValues { (_, translation) -> translation.jsonPrimitive.content }
                },
            )
    }
}
