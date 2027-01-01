package net.kikin.nubecita.core.analytics

/**
 * A typed, PII-free GA4 user property.
 *
 * User properties are string-valued in Firebase, so each variant exposes a
 * neutral wire [name] (snake_case, ≤24 chars) and a [value] derived from a typed
 * enum / boolean. v1 sets 3 of GA4's 25-property budget. Identifying values
 * (the PDS host, follower identities, etc.) are bucketed/booleanized before they
 * can reach a property — e.g. the self-hosting host becomes a bare boolean.
 */
sealed interface UserProperty {
    val name: String
    val value: String
}

/** The theme the user chose on the Appearance screen. */
enum class ThemePreference(
    val wire: String,
) {
    Light("light"),
    Dark("dark"),
    System("system"),
    NubecitaBlue("nubecita_blue"),
    Storm("storm"),
    Sunbeam("sunbeam"),
    Dusk("dusk"),
}

/** `theme_preference` — light / dark / system, or the color theme's name. */
data class Theme(
    val preference: ThemePreference,
) : UserProperty {
    override val name: String = "theme_preference"
    override val value: String = preference.wire
}

/**
 * `is_self_hosted` — whether the account lives on a non-Bluesky PDS. The host
 * itself is never sent, only this boolean.
 */
data class SelfHosted(
    val isSelfHosted: Boolean,
) : UserProperty {
    override val name: String = "is_self_hosted"
    override val value: String = isSelfHosted.toString()
}

/** `notifications_enabled` — whether push notifications are currently enabled. */
data class NotificationsEnabled(
    val enabled: Boolean,
) : UserProperty {
    override val name: String = "notifications_enabled"
    override val value: String = enabled.toString()
}

/**
 * `is_pro` — whether the device currently holds the Nubecita Pro entitlement.
 * Set from `EntitlementRepository.isPro` so paywall-funnel and engagement
 * reports can segment by Pro status. Just the boolean — never the plan, price,
 * sku, or Play account id.
 */
data class IsPro(
    val isPro: Boolean,
) : UserProperty {
    override val name: String = "is_pro"
    override val value: String = isPro.toString()
}

/**
 * `has_watch` — whether a paired watch has the Nubecita Wear app installed.
 * Set from `WearAppPresence` so retention and Pro reports can segment watch
 * owners. Just the boolean — never the watch model or node id.
 */
data class HasWatch(
    val hasWatch: Boolean,
) : UserProperty {
    override val name: String = "has_watch"
    override val value: String = hasWatch.toString()
}

/**
 * `session_state` — whether the reader is browsing as a guest or signed in,
 * so every event splits by it. Set once the session has resolved; never the
 * account itself.
 */
data class SessionStateProperty(
    val isGuest: Boolean,
) : UserProperty {
    override val name: String = "session_state"
    override val value: String = if (isGuest) "guest" else "signed_in"
}
