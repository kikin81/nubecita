package net.kikin.nubecita.feature.settings.impl

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.pm.PackageInfoCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.window.core.layout.WindowSizeClass
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import net.kikin.nubecita.data.models.BillingPeriod
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.moderation.api.SafetyAndReporting
import net.kikin.nubecita.feature.paywall.api.PaywallRoute
import net.kikin.nubecita.feature.paywall.api.PaywallSource
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.settings.api.About
import net.kikin.nubecita.feature.settings.api.Appearance
import net.kikin.nubecita.feature.settings.api.FeedPreferences
import net.kikin.nubecita.feature.settings.api.MediaAndAnimations
import net.kikin.nubecita.feature.settings.api.Moderation
import net.kikin.nubecita.feature.settings.api.Translation
import net.kikin.nubecita.feature.settings.api.WatchSettings
import net.kikin.nubecita.feature.settings.impl.ui.SettingsHeader
import net.kikin.nubecita.feature.settings.impl.ui.SettingsRow
import net.kikin.nubecita.feature.settings.impl.ui.SettingsSection
import net.kikin.nubecita.feature.settings.impl.ui.SwitchAccountRow

/**
 * Stateful Settings screen. Owns the [SettingsViewModel] + effect
 * collector + snackbar host. Delegates rendering to
 * [SettingsContent] which previews and screenshot tests can exercise
 * with fixture inputs.
 *
 * Adaptive shape (spec: "Settings screen adapts shape to window size
 * class"): the screen renders as a full-screen route below the
 * Medium width breakpoint, and as a centered modal with scrim at-or-
 * above Medium. The window-size-class read uses the project-wide
 * pattern from `:designsystem`/`MainShell`/etc. —
 * `currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeast
 * Breakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)`.
 *
 * On Sign Out success, the screen unmounts when
 * `SessionStateProvider` transitions and MainActivity replaces to
 * Login — no nav effect required.
 */
@Composable
internal fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateTo: (NavKey) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val signOutErrorMsg = stringResource(R.string.settings_signout_error)
    val switchAccountComingSoonMsg =
        stringResource(R.string.settings_switch_account_coming_soon)
    val restoreSuccessMsg = stringResource(R.string.settings_pro_restore_success)
    val restoreNothingMsg = stringResource(R.string.settings_pro_restore_nothing)
    val restoreErrorMsg = stringResource(R.string.settings_pro_restore_error)
    // Stable reference for the nav callback read inside the restarting effects
    // collector (ktlint compose:lambda-param-in-effect) — same pattern as the
    // rememberUpdatedState(onEvent) in SettingsContent.
    val currentOnNavigateTo by rememberUpdatedState(onNavigateTo)
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        // Capture the LaunchedEffect's CoroutineScope so each snackbar
        // show runs in its own child job. If we awaited
        // `snackbarHostState.showSnackbar(...)` inline inside the
        // collector, a `currentSnackbarData?.dismiss()` interrupting
        // the suspended showSnackbar would throw CancellationException,
        // propagate out of the `collect { }` lambda, and tear down the
        // entire effects coroutine — every subsequent LaunchUri /
        // snackbar effect would silently never reach the user.
        val effectScope = this
        viewModel.effects.collect { effect ->
            when (effect) {
                SettingsEffect.ShowSignOutError ->
                    effectScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(signOutErrorMsg)
                    }
                SettingsEffect.ShowSwitchAccountComingSoon ->
                    effectScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(switchAccountComingSoonMsg)
                    }
                is SettingsEffect.LaunchUri -> {
                    // Match the project-wide pattern from
                    // :feature:feed:impl/FeedScreen.kt onExternalEmbedTap:
                    // CustomTabsIntent pins to a Chrome Custom Tab when
                    // available (better UX than the system browser handing
                    // back via cold-start), and the narrowed catch swallows
                    // ONLY the documented "no CCT-capable browser installed"
                    // case. Other launch failures propagate so genuine bugs
                    // surface in logcat instead of being hidden by a
                    // blanket catch.
                    try {
                        CustomTabsIntent
                            .Builder()
                            .setShowTitle(true)
                            .build()
                            .launchUrl(context, Uri.parse(effect.uri))
                    } catch (_: ActivityNotFoundException) {
                        // No browser available — silent no-op.
                    }
                }
                SettingsEffect.OpenSystemNotificationSettings -> {
                    // Deep-link into the per-app, per-channel system
                    // notification settings. Narrow catch on
                    // ActivityNotFoundException so a genuinely unsupported
                    // OEM (no such system activity) becomes a silent no-op
                    // rather than crashing — other launch failures
                    // propagate to logcat.
                    val intent =
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        // No system activity available — silent no-op.
                    }
                }
                SettingsEffect.OpenPaywall ->
                    // Nav is a screen concern: push PaywallRoute onto MainShell's
                    // inner back stack via the host-wired callback. The VM never
                    // touches LocalMainShellNavState (same as profile sub-routes).
                    currentOnNavigateTo(PaywallRoute(PaywallSource.Settings))
                SettingsEffect.NavigateToDeveloperProfile ->
                    // Push the developer's profile onto MainShell's inner back
                    // stack. The DID is a screen-owned constant (the VM stays
                    // free of :feature:profile:api), mirroring the PaywallRoute
                    // push above. DID over handle so the link survives any
                    // future handle change.
                    currentOnNavigateTo(Profile(handle = DEVELOPER_DID))
                SettingsEffect.OpenAbout ->
                    // Push the About sub-route (screen owns the NavKey, like
                    // PaywallRoute above).
                    currentOnNavigateTo(About)
                SettingsEffect.OpenModeration ->
                    // Push the Moderation hub sub-route (screen owns the NavKey).
                    currentOnNavigateTo(Moderation)

                SettingsEffect.OpenSafetyReporting ->
                    // Push the Safety & reporting sub-route.
                    currentOnNavigateTo(SafetyAndReporting)

                SettingsEffect.OpenFeedPreferences ->
                    // Push the Feed preferences sub-route (screen owns the NavKey).
                    currentOnNavigateTo(FeedPreferences)

                SettingsEffect.OpenAppearance ->
                    // Push the Appearance sub-route (screen owns the NavKey).
                    currentOnNavigateTo(Appearance)

                SettingsEffect.OpenTranslation ->
                    currentOnNavigateTo(Translation)
                SettingsEffect.OpenMediaAndAnimations ->
                    // Push the Media and animations sub-route.
                    currentOnNavigateTo(MediaAndAnimations)

                SettingsEffect.OpenWatchSettings -> currentOnNavigateTo(WatchSettings)
                is SettingsEffect.OpenManageSubscription -> {
                    // Deep-link to the Play manage-subscription page. The screen
                    // owns the package name; the VM supplied the sku (if known).
                    // Same Custom Tab launch + narrow catch as LaunchUri.
                    try {
                        CustomTabsIntent
                            .Builder()
                            .setShowTitle(true)
                            .build()
                            .launchUrl(context, Uri.parse(manageSubscriptionUrl(effect.sku, context.packageName)))
                    } catch (_: ActivityNotFoundException) {
                        // No browser available — silent no-op.
                    }
                }
                SettingsEffect.ShowRestoreSuccess ->
                    effectScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(restoreSuccessMsg)
                    }
                SettingsEffect.ShowNothingToRestore ->
                    effectScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(restoreNothingMsg)
                    }
                SettingsEffect.ShowRestoreError ->
                    effectScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(restoreErrorMsg)
                    }
            }
        }
    }

    val versionLabel = rememberAppVersionLabel()
    val isAtLeastMedium =
        currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)

    // Created above the width branch below, so crossing 600dp (a fold, a
    // window resize) keeps the same scroll state rather than composing a new
    // one in the other wrapper. `rememberSaveable` covers process death.
    val scrollState =
        rememberSaveable(saver = ScrollState.Saver) { ScrollState(initial = state.scrollPosition ?: 0) }
    // The reader's position lives in the ViewModel, recorded when a scroll
    // ends, and is re-applied (clamped) whenever the page's maximum changes:
    // see SettingsViewState.scrollPosition. Neither flow emits per scroll
    // frame — `isScrollInProgress` flips when a scroll starts and stops, and
    // `maxValue` changes only when the page is laid out at a new size.
    LaunchedEffect(scrollState, viewModel) {
        launch {
            snapshotFlow { scrollState.isScrollInProgress }
                .drop(1)
                .filter { inProgress -> !inProgress }
                .collect { viewModel.handleEvent(SettingsEvent.ScrollSaved(scrollState.value)) }
        }
        snapshotFlow { scrollState.maxValue }.collect { max ->
            val saved = viewModel.uiState.value.scrollPosition
            if (saved != null && !scrollState.isScrollInProgress) {
                val wanted = saved.coerceAtMost(max)
                if (scrollState.value != wanted) scrollState.dispatchRawDelta((wanted - scrollState.value).toFloat())
            }
        }
    }

    if (isAtLeastMedium) {
        SettingsModalWrapper(
            onClose = onBack,
            // Gate dismissal during in-flight sign-out so the outer modal
            // matches the inner AlertDialog's guard. Without this, a
            // scrim tap or Back press mid-sign-out tears down the screen,
            // viewModelScope cancels, and a queued ShowSignOutError
            // never reaches the (now-gone) snackbar host.
            isDismissEnabled = state.status !is SettingsStatus.SigningOut,
            snackbarHostState = snackbarHostState,
        ) {
            SettingsContent(
                state = state,
                onEvent = viewModel::handleEvent,
                versionLabel = versionLabel,
                scrollState = scrollState,
            )
        }
    } else {
        SettingsScaffoldWrapper(
            onBack = onBack,
            snackbarHostState = snackbarHostState,
            modifier = modifier,
        ) { padding ->
            SettingsContent(
                state = state,
                onEvent = viewModel::handleEvent,
                versionLabel = versionLabel,
                modifier = Modifier.padding(padding),
                scrollState = scrollState,
            )
        }
    }
}

/**
 * Phone (Compact-width) wrapper — the existing Scaffold + TopAppBar
 * layout. Back arrow lives in the top-leading slot; snackbar host
 * lives in the Scaffold's standard slot.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScaffoldWrapper(
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        NubecitaIcon(
                            name = NubecitaIconName.ArrowBack,
                            contentDescription =
                                stringResource(R.string.settings_back_content_description),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        content = content,
    )
}

/**
 * Tablet / foldable / desktop (Medium-or-above width) wrapper —
 * centered modal over a scrim with an X-close affordance in the
 * top-trailing slot. Bounded by 640dp max width and 80% of the
 * available height (the section column inside is wrapped in
 * `Modifier.verticalScroll`, so taller content scrolls inside the
 * modal rather than clipping).
 *
 * Dismissal paths: tap outside the surface (scrim), press back
 * (Dialog's default), or tap the close button.
 */
@Composable
private fun SettingsModalWrapper(
    onClose: () -> Unit,
    isDismissEnabled: Boolean,
    snackbarHostState: SnackbarHostState,
    content: @Composable () -> Unit,
) {
    // 80% is a CAP, not a fixed height. heightIn(max) lets the Surface
    // shrink to natural content height when the section roster is
    // short — important on wide tablet windows where forcing 80%
    // would leave a large empty modal. When content exceeds the cap,
    // the inner verticalScroll inside SettingsContent provides
    // scrolling within the bound.
    val configuration = LocalConfiguration.current
    val maxHeightDp = (configuration.screenHeightDp * 0.80f).dp

    Dialog(
        onDismissRequest = { if (isDismissEnabled) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            tonalElevation = 6.dp,
            modifier =
                Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth(fraction = 0.92f)
                    .heightIn(max = maxHeightDp)
                    .wrapContentHeight(),
        ) {
            Box {
                Column {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        IconButton(onClick = onClose, enabled = isDismissEnabled) {
                            NubecitaIcon(
                                name = NubecitaIconName.Close,
                                contentDescription =
                                    stringResource(R.string.settings_close_content_description),
                            )
                        }
                    }
                    content()
                }
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
internal fun SettingsContent(
    state: SettingsViewState,
    onEvent: (SettingsEvent) -> Unit,
    versionLabel: String,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
) {
    // Header values are session-derived in SettingsViewModel.init: the
    // handle arrives via filterIsInstance<SignedIn>().take(1) on the
    // session flow; displayName + avatarUrl arrive after a
    // ActorProfileRepository.fetchProfile round-trip (silent failure
    // → null → header falls back to "Hi!" + initials disc). The handle
    // should always become non-null inside MainShell since the outer
    // Navigator gates entry on SignedIn; the empty-string fallback is
    // defensive and would only render in the one-frame window before
    // the flow's first emission lands.
    val handle = state.handle.orEmpty()
    val did = state.did.orEmpty()
    val displayName = state.displayName
    val avatarUrl = state.avatarUrl

    // Stabilize onEvent across recompositions — SettingsRow data classes
    // capture the onClick lambda in their structural equality, so a
    // fresh `{ onEvent(...) }` per recomp would defeat @Immutable
    // skipping and force SegmentedListItem to redraw on every state
    // change (per SettingsRow.kt's KDoc warning about caller-side
    // remembering). rememberUpdatedState gives us a stable State<T>
    // reference whose .value always points at the current onEvent.
    val currentOnEvent by rememberUpdatedState(onEvent)
    val signOutLabel = stringResource(R.string.settings_signout)
    val notificationsRowLabel = stringResource(R.string.settings_notifications_row_label)
    val messageCheckingLabel = stringResource(R.string.settings_message_checking_label)
    val messageCheckingSupporting = stringResource(R.string.settings_message_checking_supporting)
    val versionFooter = stringResource(R.string.settings_version_footer, versionLabel)
    val followDeveloperLabel = stringResource(R.string.settings_follow_developer_row_label)
    val aboutLabel = stringResource(R.string.settings_about_label)
    val termsLabel = stringResource(R.string.settings_terms_label)
    val privacyLabel = stringResource(R.string.settings_privacy_label)
    val deleteAccountLabel = stringResource(R.string.settings_delete_account_label)

    val notificationsRows =
        remember(notificationsRowLabel, messageCheckingLabel, messageCheckingSupporting, state.messageCheckingEnabled) {
            persistentListOf(
                // SettingsRow.Link semantically signals "opens an external
                // destination" — here, the OS app-notification-settings
                // page. v1 content for the canonical Notifications
                // section; in-app per-reason toggles arrive in a later
                // epic and will join this list.
                SettingsRow.Link(
                    icon = NubecitaIconName.Notifications,
                    label = notificationsRowLabel,
                    onClick = { currentOnEvent(SettingsEvent.NotificationsTapped) },
                ),
                // The single "check for new messages" toggle (design D6) —
                // gates BOTH the foreground unread poller and the background
                // DM-notification worker. Honest supporting copy spells out
                // that off means no notifications AND no unread badge.
                SettingsRow.Toggle(
                    icon = NubecitaIconName.ChatBubble,
                    label = messageCheckingLabel,
                    supportingText = messageCheckingSupporting,
                    checked = state.messageCheckingEnabled,
                    onCheckedChange = { currentOnEvent(SettingsEvent.MessageCheckingToggled(it)) },
                ),
            )
        }
    // Account card — the destructive pair grouped at the bottom. Both open a
    // path that removes something: Delete account forwards to Bluesky (where the
    // account + content live), Sign out clears this device. Both destructive-tinted.
    val accountRows =
        remember(deleteAccountLabel, signOutLabel) {
            persistentListOf(
                // Delete account → Bluesky's hosted settings (external), so Link
                // (not Action) per the SettingsRow contract — destructive-tinted.
                // Icon deferred to nubecita-8xlv (DeleteForever needs the font-pin
                // work first).
                SettingsRow.Link(
                    icon = null,
                    label = deleteAccountLabel,
                    isDestructive = true,
                    onClick = { currentOnEvent(SettingsEvent.DeleteAccountTapped) },
                ),
                SettingsRow.Action(
                    icon = NubecitaIconName.Logout,
                    label = signOutLabel,
                    isDestructive = true,
                    onClick = { currentOnEvent(SettingsEvent.SignOutTapped) },
                ),
            )
        }
    // About & legal card — consolidates the previously-floating About / Follow /
    // Version pills into one dense group and surfaces Terms + Privacy outside the
    // paywall. Version moved to the footer caption below the list.
    val aboutRows =
        remember(aboutLabel, termsLabel, privacyLabel, followDeveloperLabel) {
            persistentListOf(
                // Opens the in-app About sub-route (source, special thanks,
                // open-source licenses). Action — in-app navigation. Icon deferred
                // to nubecita-8xlv (Info needs the font-pin work first).
                SettingsRow.Action(
                    icon = null,
                    label = aboutLabel,
                    onClick = { currentOnEvent(SettingsEvent.AboutTapped) },
                ),
                // Terms / Privacy open the hosted web pages — Link (external).
                SettingsRow.Link(
                    icon = NubecitaIconName.Article,
                    label = termsLabel,
                    onClick = { currentOnEvent(SettingsEvent.TermsTapped) },
                ),
                SettingsRow.Link(
                    icon = NubecitaIconName.LockPerson,
                    label = privacyLabel,
                    onClick = { currentOnEvent(SettingsEvent.PrivacyTapped) },
                ),
                // Action, not Link: opens an *in-app* Profile route. PersonAdd reads
                // as "follow".
                SettingsRow.Action(
                    icon = NubecitaIconName.PersonAdd,
                    label = followDeveloperLabel,
                    onClick = { currentOnEvent(SettingsEvent.FollowDeveloperTapped) },
                ),
            )
        }

    // Nubecita Pro section. Two faces driven by state.isPro: an upsell row
    // (non-Pro) that opens the paywall, or the current-plan info + manage +
    // restore rows (Pro). The current-plan caption is composed here from the
    // resolved period + store-localized price (localized via stringResource;
    // the VM exposes them structurally) and falls back to a neutral "Active".
    val proSectionLabel = stringResource(R.string.settings_pro_section_label)
    val proUpsellLabel = stringResource(R.string.settings_pro_upsell_label)
    val proUpsellSupporting = stringResource(R.string.settings_pro_upsell_supporting)
    val proMemberLabel = stringResource(R.string.settings_pro_member_label)
    val proManageLabel = stringResource(R.string.settings_pro_manage_label)
    val proRestoreLabel = stringResource(R.string.settings_pro_restore_label)
    val planPrice = state.currentPlanFormattedPrice
    val proCurrentPlanCaption =
        when {
            state.currentPlanPeriod == BillingPeriod.Annual && planPrice != null ->
                stringResource(R.string.settings_pro_current_plan_annual, planPrice)
            state.currentPlanPeriod == BillingPeriod.Monthly && planPrice != null ->
                stringResource(R.string.settings_pro_current_plan_monthly, planPrice)
            state.currentPlanPeriod == BillingPeriod.Lifetime && planPrice != null ->
                stringResource(R.string.settings_pro_current_plan_lifetime, planPrice)
            else -> stringResource(R.string.settings_pro_current_plan_active)
        }
    val proRows =
        remember(
            state.isPro,
            state.isLifetime,
            proCurrentPlanCaption,
            proUpsellLabel,
            proUpsellSupporting,
            proMemberLabel,
            proManageLabel,
            proRestoreLabel,
        ) {
            if (state.isPro) {
                buildList {
                    add(
                        SettingsRow.Info(
                            icon = NubecitaIconName.WorkspacePremium,
                            label = proMemberLabel,
                            supportingText = proCurrentPlanCaption,
                        ),
                    )
                    if (!state.isLifetime) {
                        add(
                            SettingsRow.Action(
                                icon = null,
                                label = proManageLabel,
                                onClick = { currentOnEvent(SettingsEvent.ManageSubscriptionTapped) },
                            ),
                        )
                    }
                    add(
                        SettingsRow.Action(
                            icon = null,
                            label = proRestoreLabel,
                            onClick = { currentOnEvent(SettingsEvent.RestorePurchasesTapped) },
                        ),
                    )
                }.toPersistentList()
            } else {
                persistentListOf(
                    SettingsRow.Action(
                        icon = NubecitaIconName.WorkspacePremium,
                        label = proUpsellLabel,
                        supportingText = proUpsellSupporting,
                        onClick = { currentOnEvent(SettingsEvent.ProUpsellTapped) },
                    ),
                )
            }
        }

    // Content & moderation section (canonical slot 4). A single "Moderation"
    // row → the Moderation hub (content filters + blocked accounts), keeping
    // the Settings page lean as more moderation tools land.
    val moderationLabel = stringResource(R.string.settings_moderation_label)
    val safetyReportingLabel = stringResource(R.string.settings_safety_reporting_label)
    val feedPreferencesLabel = stringResource(R.string.settings_feed_preferences_label)
    val contentModerationSectionLabel = stringResource(R.string.settings_content_moderation_section)
    // "Display" — slot 2 of the canonical roster, previously unfilled. The row
    // captions itself with the active theme so the setting is legible without
    // opening the sub-page.
    val displaySectionLabel = stringResource(R.string.settings_display_section)
    val appearanceLabel = stringResource(R.string.appearance_row_label)
    val appearanceValue = stringResource(state.theme.labelRes())
    val mediaLabel = stringResource(R.string.media_row_label)
    // Captioned with the video-autoplay choice, not the GIF toggle: autoplay is
    // the data-cost setting people come here to change, and a two-value caption
    // would not fit the row.
    val mediaValue = stringResource(R.string.media_row_value, stringResource(state.autoplay.labelRes()))
    val translationLabel = stringResource(R.string.translation_row_label)
    val displayRows =
        remember(appearanceLabel, appearanceValue, mediaLabel, mediaValue, translationLabel) {
            persistentListOf(
                SettingsRow.Action(
                    icon = NubecitaIconName.Palette,
                    label = appearanceLabel,
                    supportingText = appearanceValue,
                    onClick = { currentOnEvent(SettingsEvent.AppearanceTapped) },
                ),
                SettingsRow.Action(
                    icon = NubecitaIconName.PlayArrow,
                    label = mediaLabel,
                    supportingText = mediaValue,
                    onClick = { currentOnEvent(SettingsEvent.MediaAndAnimationsTapped) },
                ),
                SettingsRow.Action(
                    icon = NubecitaIconName.Language,
                    label = translationLabel,
                    // Uncaptioned: the setting's value is three lists and a
                    // switch, and any one-line summary of that would be a
                    // half-truth. The sub-page is one tap away.
                    onClick = { currentOnEvent(SettingsEvent.TranslationTapped) },
                ),
            )
        }

    // Only with a paired watch that has the Wear app (state.hasWatchApp): the
    // page has nothing to configure otherwise.
    val watchLabel = stringResource(R.string.watch_row_label)
    val watchValue = pluralStringResource(R.plurals.watch_row_value, state.watchFeedCount, state.watchFeedCount)
    val watchRows =
        remember(state.hasWatchApp, watchLabel, watchValue) {
            if (state.hasWatchApp) {
                persistentListOf(
                    SettingsRow.Action(
                        icon = NubecitaIconName.Watch,
                        label = watchLabel,
                        supportingText = watchValue,
                        onClick = { currentOnEvent(SettingsEvent.WatchTapped) },
                    ),
                )
            } else {
                persistentListOf()
            }
        }

    val contentModerationRows =
        remember(safetyReportingLabel, moderationLabel, feedPreferencesLabel) {
            persistentListOf(
                // Feed preferences sits above Moderation: it governs what the
                // timeline shows, which users reach for far more often than the
                // label/block tools behind the Moderation hub.
                SettingsRow.Action(
                    icon = NubecitaIconName.Home,
                    label = feedPreferencesLabel,
                    onClick = { currentOnEvent(SettingsEvent.FeedPreferencesTapped) },
                ),
                SettingsRow.Action(
                    icon = NubecitaIconName.Flag,
                    label = safetyReportingLabel,
                    onClick = { currentOnEvent(SettingsEvent.SafetyReportingTapped) },
                ),
                SettingsRow.Action(
                    icon = null,
                    label = moderationLabel,
                    onClick = { currentOnEvent(SettingsEvent.ModerationTapped) },
                ),
            )
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SettingsHeader(
            handle = handle,
            did = did,
            displayName = displayName,
            avatarUrl = avatarUrl,
            onManageAccountClick = { onEvent(SettingsEvent.ManageAccountTapped) },
        )
        SwitchAccountRow(
            handle = handle,
            did = did,
            displayName = displayName,
            avatarUrl = avatarUrl,
            onTap = { onEvent(SettingsEvent.SwitchAccountTapped) },
        )
        // Nubecita Pro section sits up top (under the identity rows) for
        // upsell visibility; always rendered (upsell row when non-Pro,
        // manage/restore rows when Pro).
        SettingsSection(rows = proRows, label = proSectionLabel)
        // Canonical section roster (spec: feature-settings — "Settings
        // screen renders sections in a canonical fixed order"). Sections
        // that don't have content yet are omitted entirely so the empty-
        // section caption rule from the spec is satisfied:
        //
        //   1. Open links & sharing — filled by nubecita-ajty
        //   2. Display              — Appearance / theme (nubecita-wqb8)
        //   3. Notifications        — system-settings deep-link today
        //                              (v1 content); in-app per-reason
        //                              toggles arrive in a later epic.
        //   4. Content & moderation — Content filters row (nubecita-twmt.2)
        //   5. About & legal         — About, Terms, Privacy, Follow developer
        //   6. Account               — Delete account + Sign Out (destructive)
        //   7. Data usage           — filled by nubecita-37to.8
        // (Version renders as a footer caption below the cards, not a row.)
        SettingsSection(rows = displayRows, label = displaySectionLabel)
        // Watch (Wear OS companion): its own card, present only with a watch.
        if (watchRows.isNotEmpty()) SettingsSection(rows = watchRows)
        SettingsSection(rows = notificationsRows)
        SettingsSection(rows = contentModerationRows, label = contentModerationSectionLabel)
        // About & legal above the destructive Account card, which sits last.
        SettingsSection(rows = aboutRows)
        SettingsSection(rows = accountRows)
        // Footer: version (moved out of the list so every row stays a uniform
        // action height) + transparency note that non-English UI translations are
        // AI/machine-generated (in-repo strings and any Play Console translations).
        Text(
            text = versionFooter,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        )
        Text(
            text = stringResource(R.string.settings_translation_disclosure),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        )
    }

    if (state.confirmDialogOpen) {
        SignOutConfirmDialog(
            isSigningOut = state.status is SettingsStatus.SigningOut,
            onConfirm = { onEvent(SettingsEvent.ConfirmSignOut) },
            onDismiss = { onEvent(SettingsEvent.DismissDialog) },
        )
    }
}

// The developer's stable AT Protocol DID (franciscovelazquez.com). Used as the
// actor for the "Follow the developer" row's Profile push. A DID rather than a
// handle so the link keeps resolving if the handle ever changes.
private const val DEVELOPER_DID = "did:plc:q4zug2rt47ntodpsxlkfbkmy"

/**
 * Build the Google Play manage-subscription deep link. With a known [sku] it
 * lands directly on that subscription; without one it opens the package's
 * subscription list. [packageName] is the screen-owned app package (the VM has
 * no Context). Renders through a Chrome Custom Tab like the other external
 * links, and the Play Store app intercepts the https URL when installed.
 */
private fun manageSubscriptionUrl(
    sku: String?,
    packageName: String,
): String =
    // Built via Uri.Builder so query values are percent-encoded — Play SKUs can
    // carry reserved characters (e.g. the `subId:basePlanId` colon form), and
    // raw interpolation would emit an ambiguous URL.
    Uri
        .Builder()
        .scheme("https")
        .authority("play.google.com")
        .appendPath("store")
        .appendPath("account")
        .appendPath("subscriptions")
        .appendQueryParameter("package", packageName)
        .apply { if (!sku.isNullOrBlank()) appendQueryParameter("sku", sku) }
        .build()
        .toString()

// Runtime-read versionName + versionCode via PackageManager so :feature:settings:impl
// doesn't need its own BuildConfig. The (String, Int) overload is deprecated on
// API 33+ in favor of (String, PackageInfoFlags); SDK-gate so compileSdk 37 doesn't
// surface a deprecation warning on every build, while still working on minSdk 24.
// PackageInfoCompat covers the deprecated-on-API-28 versionCode getter.
@Composable
private fun rememberAppVersionLabel(): String {
    val context = LocalContext.current
    val unknown = stringResource(R.string.settings_version_unknown)
    return remember(context, unknown) {
        try {
            val info =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0L),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }
            val name = info.versionName ?: unknown
            val code = PackageInfoCompat.getLongVersionCode(info)
            "$name ($code)"
        } catch (_: PackageManager.NameNotFoundException) {
            unknown
        }
    }
}

@Composable
private fun SignOutConfirmDialog(
    isSigningOut: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isSigningOut) onDismiss() },
        title = { Text(stringResource(R.string.settings_signout_dialog_title)) },
        text = { Text(stringResource(R.string.settings_signout_dialog_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isSigningOut) {
                if (isSigningOut) {
                    // nubecita-allow-raw-progress: in-button micro-spinner with
                    // a tuned strokeWidth the brand wavy component doesn't expose.
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(stringResource(R.string.settings_signout_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSigningOut) {
                Text(stringResource(R.string.settings_signout_dialog_cancel))
            }
        },
    )
}
