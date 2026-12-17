package net.kikin.nubecita.shell

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.core.common.navigation.EntryContentGate
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.ReportSignInPrompt
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.common.navigation.isGuestAccessible
import net.kikin.nubecita.designsystem.component.SignInPrompt
import net.kikin.nubecita.designsystem.component.SignInPromptVariant
import net.kikin.nubecita.feature.chats.api.Chat
import net.kikin.nubecita.feature.chats.api.Chats
import net.kikin.nubecita.feature.notifications.api.NotificationsTab
import net.kikin.nubecita.feature.profile.api.Profile

/**
 * Shows a guest the sign-in prompt in place of a private screen.
 *
 * While [isGuest] is true, an entry whose key is not guest-accessible renders
 * [SignInPrompt] and its real content, and so its ViewModel, is never
 * composed. This covers the private tab roots (Notifications, Chats, You) and
 * any private entry restored from saved state. Such an entry also drops its
 * route's metadata, so the prompt is laid out as a single pane: a private tab
 * root is a list pane, and beside it a guest would get a detail placeholder
 * ("Select a conversation") they cannot act on.
 *
 * A gate is built for one value of [isGuest]. When the session starts,
 * `MainShell` builds a new one, the entries are rebuilt with the same content
 * keys, and the same entry composes its real content with no navigation.
 */
internal class GuestEntryGate(
    private val isGuest: Boolean,
) : EntryContentGate {
    @Composable
    override fun Content(
        key: NavKey,
        content: @Composable () -> Unit,
    ) {
        if (isGated(key)) {
            GuestPrompt(variant = key.signInPromptVariant(), trigger = key.signInPromptTrigger())
        } else {
            content()
        }
    }

    override fun metadata(
        key: NavKey,
        metadata: Map<String, Any>,
    ): Map<String, Any> = if (isGated(key)) emptyMap() else metadata

    private fun isGated(key: NavKey): Boolean = isGuest && !key.isGuestAccessible
}

@Composable
private fun GuestPrompt(
    variant: SignInPromptVariant,
    trigger: SignInTrigger,
    modifier: Modifier = Modifier,
) {
    val launcher = LocalSignInLauncher.current
    ReportSignInPrompt(trigger)
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
    ) { padding ->
        SignInPrompt(
            variant = variant,
            onSignIn = { launcher.signIn(trigger) },
            onCreateAccount = { launcher.createAccount(trigger) },
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        )
    }
}

/** The prompt's copy for a private route; routes with no copy of their own share the generic one. */
internal fun NavKey.signInPromptVariant(): SignInPromptVariant =
    when (this) {
        NotificationsTab -> SignInPromptVariant.Notifications
        Chats, is Chat -> SignInPromptVariant.Chats
        is Profile -> SignInPromptVariant.You
        else -> SignInPromptVariant.Generic
    }

/** What the analytics `trigger` reports for the prompt in place of a private route. */
internal fun NavKey.signInPromptTrigger(): SignInTrigger =
    when (this) {
        NotificationsTab -> SignInTrigger.TabNotifications
        Chats, is Chat -> SignInTrigger.TabChats
        is Profile -> SignInTrigger.TabProfile
        else -> SignInTrigger.Other
    }
