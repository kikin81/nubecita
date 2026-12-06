package net.kikin.nubecita.feature.onboarding.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * The one-time welcome for an account that follows nobody: Welcome → Interests →
 * Follow people → Pick feeds. Pushed onto `MainShell`'s back stack by the shell
 * itself, never by a screen; full-screen on phones, a dialog from 840dp.
 */
@Serializable data object NewAccountWelcome : NavKey
