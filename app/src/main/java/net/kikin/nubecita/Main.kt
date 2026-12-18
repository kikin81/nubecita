@file:Suppress("ktlint:standard:filename")

package net.kikin.nubecita

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.GuestAccessible

/**
 * The outer route that hosts `MainShell`.
 *
 * [session] numbers the shell, not the account: when a session ends the
 * router replaces the shell with `Main(session + 1)`, and the new key makes
 * the outer `NavDisplay` drop the old entry, its ViewModels and its saved
 * state. Replacing `Main` with an equal `Main` would keep all three, so a
 * signed-out reader could reach the last account's chat thread with Back.
 * Signing in keeps the number, and with it the guest's shell.
 */
@Serializable
data class Main(
    val session: Int = 0,
) : NavKey,
    GuestAccessible
