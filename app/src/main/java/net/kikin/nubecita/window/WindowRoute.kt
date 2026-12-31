package net.kikin.nubecita.window

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import kotlin.reflect.KClass

/**
 * What a window opens on, as text that a later version of the app can still read: the windows
 * that are open outlive an update. So the names here never change, and they are not class
 * names, which the release build renames.
 */
internal object WindowRoute {
    private class Screen<T : NavKey>(
        val name: String,
        val type: KClass<T>,
        val serializer: KSerializer<T>,
    ) {
        @Suppress("UNCHECKED_CAST")
        fun encode(route: NavKey): JsonObject = Json.encodeToJsonElement(serializer, route as T).jsonObject
    }

    private val screens =
        listOf(
            Screen("post", PostDetailRoute::class, PostDetailRoute.serializer()),
            Screen("profile", Profile::class, Profile.serializer()),
            Screen("photo", MediaViewerRoute::class, MediaViewerRoute.serializer()),
        )

    /** Throws for a route that isn't in [screens]: add it there before offering it a window. */
    fun encode(route: NavKey): String {
        val screen = requireNotNull(screens.firstOrNull { it.type == route::class }) { "No window opens on ${route::class}" }
        return JsonObject(mapOf(NAME to JsonPrimitive(screen.name)) + screen.encode(route)).toString()
    }

    /** Null for text no version of this app wrote. */
    fun decode(text: String): NavKey? =
        try {
            val fields = Json.parseToJsonElement(text).jsonObject
            val name = fields[NAME]?.jsonPrimitive?.content
            screens.firstOrNull { it.name == name }?.let { Json.decodeFromJsonElement(it.serializer, JsonObject(fields - NAME)) }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            // The text is JSON, but not an object.
            null
        }

    private const val NAME = "screen"
}
