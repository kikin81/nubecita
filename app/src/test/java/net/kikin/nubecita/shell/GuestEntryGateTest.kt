package net.kikin.nubecita.shell

import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.feature.chats.api.Chats
import net.kikin.nubecita.feature.notifications.api.NotificationsTab
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.settings.api.Settings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class GuestEntryGateTest {
    @Test
    fun `each private tab's prompt reports its own trigger`() {
        assertEquals(SignInTrigger.TabNotifications, NotificationsTab.signInPromptTrigger())
        assertEquals(SignInTrigger.TabChats, Chats.signInPromptTrigger())
        assertEquals(SignInTrigger.TabProfile, Profile().signInPromptTrigger())
    }

    @Test
    fun `a private route with no prompt of its own reports other`() {
        assertEquals(SignInTrigger.Other, Settings.signInPromptTrigger())
    }
}
