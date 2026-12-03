package net.kikin.nubecita.feature.chats.impl

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.testing.android.HiltTestActivity
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.feature.chats.impl.ui.ConvoListItem
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.time.Instant

/**
 * A mouse right-click on a message bubble opens the same menu a long-press does
 * (reactions, Reply, Copy). A conversation row has no long-press menu (long-press
 * selects it), so a right-click there must at least not open the conversation.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
class ChatContextMenuTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeTestRule = createAndroidComposeRule<HiltTestActivity>()

    private val replyLabel: String
        get() = composeTestRule.activity.getString(R.string.chat_reply_action)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun rightClickOnBubbleOpensTheLongPressMenu() {
        setChat()

        composeTestRule.onNodeWithText(MESSAGE_TEXT).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(replyLabel).assertIsDisplayed()
    }

    @Test
    fun longPressOnBubbleStillOpensTheMenu() {
        setChat()

        composeTestRule.onNodeWithText(MESSAGE_TEXT).performTouchInput { longClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(replyLabel).assertIsDisplayed()
    }

    @Test
    fun rightClickOnConvoRowDoesNotOpenTheConversation() {
        var opened = 0
        var longPressed = 0
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                ConvoListItem(
                    item = CONVO,
                    index = 0,
                    count = 1,
                    onClick = { opened++ },
                    onLongClick = { longPressed++ },
                )
            }
        }

        composeTestRule.onNodeWithText(CONVO.displayName.orEmpty()).performMouseInput { rightClick() }
        composeTestRule.waitForIdle()

        assertEquals("a right-click must not open the conversation", 0, opened)
        assertEquals(0, longPressed)
    }

    private fun setChat() {
        composeTestRule.setContent {
            NubecitaTheme(dynamicColor = false) {
                ChatScreenContent(state = STATE, onEvent = {}, textFieldState = TextFieldState())
            }
        }
        composeTestRule.waitForIdle()
    }

    private companion object {
        const val MESSAGE_TEXT = "Quick coffee?"

        val STATE =
            ChatScreenViewState(
                header =
                    ChatHeader.Direct(
                        did = "did:plc:alice",
                        handle = "alice.bsky.social",
                        displayName = "Alice",
                        avatarUrl = null,
                    ),
                canPost = true,
                status =
                    ChatLoadStatus.Loaded(
                        items =
                            persistentListOf(
                                ThreadItem.Message(
                                    message =
                                        MessageUi(
                                            id = "m1",
                                            senderDid = "did:plc:alice",
                                            isOutgoing = false,
                                            text = MESSAGE_TEXT,
                                            isDeleted = false,
                                            sentAt = Instant.parse("2026-05-14T17:28:00Z"),
                                            embed = null,
                                            sendStatus = MessageSendStatus.Sent,
                                        ),
                                    runIndex = 0,
                                    runCount = 1,
                                    showAvatar = true,
                                ),
                            ),
                    ),
            )

        val CONVO =
            ConvoRowUi.Direct(
                convoId = "c1",
                otherUserDid = "did:plc:alice",
                otherUserHandle = "alice.bsky.social",
                displayName = "Alice Chen",
                avatarUrl = null,
                lastMessageSnippet = "see you soon",
                lastMessageFromViewer = false,
                lastMessageIsAttachment = false,
                sentAt = Instant.parse("2026-05-14T17:28:00Z"),
            )
    }
}
