package net.kikin.nubecita.feature.chats.impl.di

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.common.navigation.EntryProviderInstaller
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.MainShell
import net.kikin.nubecita.core.common.navigation.adaptiveDialog
import net.kikin.nubecita.core.postinteractions.ui.openRecordCard
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.adaptive.nubecitaListPane
import net.kikin.nubecita.designsystem.component.DetailPaneEmptyState
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.chats.api.AddGroupMembers
import net.kikin.nubecita.feature.chats.api.Chat
import net.kikin.nubecita.feature.chats.api.ChatSettings
import net.kikin.nubecita.feature.chats.api.Chats
import net.kikin.nubecita.feature.chats.api.GroupDetails
import net.kikin.nubecita.feature.chats.api.GroupJoinPreview
import net.kikin.nubecita.feature.chats.api.GroupJoinRequests
import net.kikin.nubecita.feature.chats.api.ManageJoinLink
import net.kikin.nubecita.feature.chats.api.NewChat
import net.kikin.nubecita.feature.chats.api.NewGroup
import net.kikin.nubecita.feature.chats.impl.AddGroupMembersScreen
import net.kikin.nubecita.feature.chats.impl.AddGroupMembersViewModel
import net.kikin.nubecita.feature.chats.impl.ChatScreen
import net.kikin.nubecita.feature.chats.impl.ChatSettingsScreen
import net.kikin.nubecita.feature.chats.impl.ChatSettingsViewModel
import net.kikin.nubecita.feature.chats.impl.ChatViewModel
import net.kikin.nubecita.feature.chats.impl.ChatsScreen
import net.kikin.nubecita.feature.chats.impl.GroupDetailsScreen
import net.kikin.nubecita.feature.chats.impl.GroupDetailsViewModel
import net.kikin.nubecita.feature.chats.impl.GroupJoinPreviewScreen
import net.kikin.nubecita.feature.chats.impl.GroupJoinPreviewViewModel
import net.kikin.nubecita.feature.chats.impl.GroupJoinRequestsScreen
import net.kikin.nubecita.feature.chats.impl.GroupJoinRequestsViewModel
import net.kikin.nubecita.feature.chats.impl.ManageJoinLinkScreen
import net.kikin.nubecita.feature.chats.impl.ManageJoinLinkViewModel
import net.kikin.nubecita.feature.chats.impl.NewChatScreen
import net.kikin.nubecita.feature.chats.impl.NewGroupScreen
import net.kikin.nubecita.feature.chats.impl.selectedConvoId
import net.kikin.nubecita.feature.chats.impl.selectedOtherUserDid
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.search.api.Hashtag

@Module
@InstallIn(SingletonComponent::class)
internal object ChatsNavigationModule {
    @OptIn(ExperimentalMaterial3AdaptiveApi::class)
    @Provides
    @IntoSet
    @MainShell
    fun provideChatsEntries(): EntryProviderInstaller =
        {
            entry<Chats>(
                // List pane of MainShell's inner NavDisplay ListDetailSceneStrategy.
                // Compact widths collapse to single-pane (placeholder never
                // composed); Medium/Expanded show the convo list left with the
                // placeholder filling the detail pane until a Chat thread is
                // pushed. Same opt-in Feed/Profile use.
                metadata =
                    nubecitaListPane(
                        detailPlaceholder = {
                            DetailPaneEmptyState(
                                icon = NubecitaIconName.ChatBubble,
                                message = stringResource(R.string.nubecita_detail_pane_select_conversation),
                            )
                        },
                    ),
            ) {
                val navState = LocalMainShellNavState.current
                // The open thread's convoId, derived from the back stack — drives
                // the list pane's selected-row highlight on Medium/Expanded. Reading
                // `backStack` (a SnapshotStateList) here recomposes the list on
                // navigation. Null on Compact's list view (no thread on the
                // stack) and harmless when a thread covers the list full-screen.
                val selectedConvoId = selectedConvoId(navState.backStack)
                // Fallback highlight key for a profile-initiated DM (opened by did,
                // its convoId resolved only after navigating) so its row still highlights.
                val selectedOtherUserDid = selectedOtherUserDid(navState.backStack)
                ChatsScreen(
                    // replaceTop (not add): selecting a conversation swaps the
                    // open detail pane instead of stacking threads, so Back from
                    // a thread returns to the list/placeholder. At the list home
                    // (`[Chats]`, e.g. on a phone) replaceTop degrades to a plain
                    // push, so Compact behavior is unchanged.
                    onNavigateToChat = { convoId -> navState.replaceTop(Chat(convoId = convoId)) },
                    onNewChat = { navState.add(NewChat) },
                    onNewGroup = { navState.add(NewGroup) },
                    selectedConvoId = selectedConvoId,
                    selectedOtherUserDid = selectedOtherUserDid,
                    onNavigateToChatSettings = { navState.add(ChatSettings) },
                    // Contextual-action sub-routes (Profile / Report / Block) —
                    // a plain push onto the inner back stack. Profile is a tab
                    // sub-route; Report / Block carry adaptiveDialog() metadata
                    // from :feature:moderation, so they render full-screen on
                    // Compact and as a centered Dialog on Medium / Expanded.
                    onNavigateTo = { key -> navState.add(key) },
                )
            }
            entry<NewChat> {
                val navState = LocalMainShellNavState.current
                NewChatScreen(onBack = { navState.removeLast() })
            }
            entry<NewGroup> {
                val navState = LocalMainShellNavState.current
                NewGroupScreen(
                    viewModel = hiltViewModel(),
                    onCreated = { convoId -> navState.replaceTop(Chat(convoId = convoId)) },
                    onBack = { navState.removeLast() },
                )
            }
            // adaptiveDialog(): full-screen on Compact, centered Dialog on
            // Medium / Expanded — the AdaptiveDialogSceneStrategy in :app reads
            // this metadata. Plain @HiltViewModel (no assisted factory): the
            // account-global declaration carries no per-route arguments.
            entry<ChatSettings>(metadata = adaptiveDialog()) {
                val navState = LocalMainShellNavState.current
                ChatSettingsScreen(
                    viewModel = hiltViewModel<ChatSettingsViewModel>(),
                    onNavigateBack = { navState.removeLast() },
                )
            }
            entry<Chat>(
                // Detail pane of the list-detail strategy — renders in the right
                // pane on Medium/Expanded, full-screen on Compact.
                metadata = ListDetailSceneStrategy.detailPane(),
            ) { chat ->
                val navState = LocalMainShellNavState.current
                val context = LocalContext.current
                val viewModel =
                    hiltViewModel<ChatViewModel, ChatViewModel.Factory>(
                        creationCallback = { factory -> factory.create(chat) },
                    )
                ChatScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navState.removeLast() },
                    onNavigateToPost = { uri -> navState.add(PostDetailRoute(postUri = uri)) },
                    // `Profile.handle` resolves a DID or a handle interchangeably
                    // (see its KDoc), so a mention's raw DID routes directly — no
                    // handle lookup needed just to open the screen.
                    onNavigateToProfile = { did -> navState.add(Profile(handle = did)) },
                    onNavigateToGroupDetails = { convoId -> navState.add(GroupDetails(convoId = convoId)) },
                    onNavigateToHashtag = { tag -> navState.add(Hashtag(tag = tag)) },
                    onOpenRecordCard = { card -> context.openRecordCard(card, onNavigate = navState::add) },
                )
            }
            // adaptiveDialog(): full-screen on Compact, centered Dialog on
            // Medium / Expanded. Assisted-injected like Chat — GroupDetailsViewModel
            // takes the GroupDetails route (its convoId) via its factory.
            entry<GroupDetails>(metadata = adaptiveDialog()) { route ->
                val navState = LocalMainShellNavState.current
                val viewModel =
                    hiltViewModel<GroupDetailsViewModel, GroupDetailsViewModel.Factory>(
                        creationCallback = { factory -> factory.create(route) },
                    )
                GroupDetailsScreen(
                    viewModel = viewModel,
                    convoId = route.convoId,
                    onBack = { navState.removeLast() },
                    onLeft = {
                        // Close Group details, then the group's thread beneath it (the
                        // list-detail pane on Medium/Expanded) — the viewer is no longer in it.
                        navState.removeLast()
                        val below = navState.backStack.lastOrNull()
                        if (below is Chat && below.convoId == route.convoId) navState.removeLast()
                    },
                    onNavigateTo = { key -> navState.add(key) },
                )
            }
            // adaptiveDialog(): full-screen on Compact, centered Dialog on
            // Medium / Expanded. Assisted-injected — AddGroupMembersViewModel
            // takes the AddGroupMembers route via its factory. On success it sets
            // a one-shot result (the invited count) keyed by convoId that
            // GroupDetailsScreen consumes on the way back, then pops itself.
            entry<AddGroupMembers>(metadata = adaptiveDialog()) { route ->
                val navState = LocalMainShellNavState.current
                val viewModel =
                    hiltViewModel<AddGroupMembersViewModel, AddGroupMembersViewModel.Factory>(
                        creationCallback = { factory -> factory.create(route) },
                    )
                AddGroupMembersScreen(
                    viewModel = viewModel,
                    onAdded = { count ->
                        navState.setResult("group_members_added:${route.convoId}", count)
                        navState.removeLast()
                    },
                    onBack = { navState.removeLast() },
                )
            }
            // adaptiveDialog(): full-screen on Compact, centered Dialog on
            // Medium / Expanded. Assisted-injected — GroupJoinRequestsViewModel
            // takes the GroupJoinRequests route via its factory. On a roster
            // change (an approved request joins the group) it sets a one-shot
            // result keyed by convoId that GroupDetailsScreen consumes on the
            // way back to refresh its member list.
            entry<GroupJoinRequests>(metadata = adaptiveDialog()) { route ->
                val navState = LocalMainShellNavState.current
                val viewModel =
                    hiltViewModel<GroupJoinRequestsViewModel, GroupJoinRequestsViewModel.Factory>(
                        creationCallback = { factory -> factory.create(route) },
                    )
                GroupJoinRequestsScreen(
                    viewModel = viewModel,
                    onRosterChanged = { navState.setResult("group_roster_refresh:${route.convoId}", true) },
                    onBack = { navState.removeLast() },
                )
            }
            // adaptiveDialog(): full-screen on Compact, centered Dialog on Medium / Expanded.
            // Assisted-injected — ManageJoinLinkViewModel takes the ManageJoinLink route via its
            // factory. No result-passing: the link lives on its own screen and GroupDetails does
            // not display link state, so there's nothing to refresh on the way back.
            entry<ManageJoinLink>(metadata = adaptiveDialog()) { route ->
                val navState = LocalMainShellNavState.current
                val viewModel =
                    hiltViewModel<ManageJoinLinkViewModel, ManageJoinLinkViewModel.Factory>(
                        creationCallback = { factory -> factory.create(route) },
                    )
                ManageJoinLinkScreen(
                    viewModel = viewModel,
                    onBack = { navState.removeLast() },
                )
            }
            // adaptiveDialog(): full-screen on Compact, centered Dialog on Medium / Expanded.
            // Reached via the GroupJoinDeepLinkModule matcher (an external invite link), pushed onto
            // the current tab by MainShell's deep-link drain. onJoin swaps the preview for the group
            // thread (mirrors NewGroup's post-create navigation); a pending request stays on-screen.
            entry<GroupJoinPreview>(metadata = adaptiveDialog()) { route ->
                val navState = LocalMainShellNavState.current
                val viewModel =
                    hiltViewModel<GroupJoinPreviewViewModel, GroupJoinPreviewViewModel.Factory>(
                        creationCallback = { factory -> factory.create(route) },
                    )
                GroupJoinPreviewScreen(
                    viewModel = viewModel,
                    onJoin = { convoId -> navState.replaceTop(Chat(convoId = convoId)) },
                    onClose = { navState.removeLast() },
                )
            }
        }
}
