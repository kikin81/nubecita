package net.kikin.nubecita.core.profile

/**
 * The account asks to be shown only to signed-in viewers (the
 * `!no-unauthenticated` label) and the reader is signed out.
 *
 * The public AppView returns such a profile to an unauthenticated caller
 * anyway, so the repositories that fetch one withhold it and fail with this
 * instead. It is not a failure to retry, and not "gone": the same profile
 * loads once the reader signs in.
 */
class SignedInOnlyProfileException : Exception("profile is shown to signed-in viewers only")
