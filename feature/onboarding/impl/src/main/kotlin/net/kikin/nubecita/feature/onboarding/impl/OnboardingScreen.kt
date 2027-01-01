package net.kikin.nubecita.feature.onboarding.impl

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.adaptive.insetsOffHinge
import net.kikin.nubecita.designsystem.component.NubecitaLogomark
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.icon.mirror
import net.kikin.nubecita.designsystem.sizing
import net.kikin.nubecita.designsystem.spacing
import net.kikin.nubecita.feature.login.api.Login

/**
 * Root composable for the onboarding flow. Wires the Hilt-injected
 * [OnboardingViewModel] to the stateless [OnboardingScreen] overload.
 *
 * Every exit marks the intro seen and `SessionRouter` (in `:app`) moves the
 * outer stack when the flag flips: Skip and "Browse first" land on the shell
 * as a guest. "Sign in" first pushes `Login` above the intro, here and
 * synchronously, so the router keeps it and lands on `[Main, Login]`. Pushing
 * it from an effect after the write would race the router, which removes this
 * screen, and its effect collector, as soon as the flag flips.
 */
@Composable
fun OnboardingScreen(
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    // `uiState` is `OnboardingState` (an empty data object today). Collected
    // for shape uniformity with other screens — if onboarding ever grows
    // observable state, the screen already has the wiring.
    @Suppress("UNUSED_VARIABLE")
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val navigator = LocalAppNavigator.current

    OnboardingScreen(
        onEvent = { event ->
            // A double tap must not stack a second Login.
            if (event == OnboardingEvent.SignIn && navigator.backStack.lastOrNull() != Login) {
                navigator.goTo(Login)
            }
            viewModel.handleEvent(event)
        },
        modifier = modifier,
    )
}

@Composable
internal fun OnboardingScreen(
    onEvent: (OnboardingEvent) -> Unit,
    modifier: Modifier = Modifier,
    initialPage: Int = 0,
) {
    val pages = remember { OnboardingPage.entries }
    val pagerState =
        rememberPagerState(initialPage = initialPage) { pages.size }
    val isOnLastPage = pagerState.currentPage == pages.lastIndex

    // Use a Column layout instead of Scaffold's topBar/bottomBar slots.
    // M3 1.5.0-alpha20's Scaffold + HorizontalPager combination drives a
    // double-render glitch where the bottomBar slot's content gets re-drawn
    // inside the pager content area. Bisecting (no-pager → no ghost) and
    // (no-bottomBar → no ghost) confirmed the interaction. Column avoids
    // the slot-based subcomposition path entirely. Insets are applied
    // manually to the top + bottom siblings.
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    // Off the fold of a device held like a book, too.
                    WindowInsets.safeDrawing.union(insetsOffHinge()).only(WindowInsetsSides.Horizontal),
                ),
    ) {
        OnboardingTopBar(
            isOnLastPage = isOnLastPage,
            onSkip = { onEvent(OnboardingEvent.Skip) },
            onBrowseFirst = { onEvent(OnboardingEvent.BrowseFirst) },
        )
        // Adaptive width-cap: on tablets / unfolded foldables the pager
        // and bottom bar would otherwise stretch edge-to-edge and the
        // FAB would be visually divorced from the page copy. Capping at
        // 600dp centers the content with a backdrop on Expanded widths,
        // giving a modal-like read; on Compact widths the cap is a
        // no-op so phones render full-width as before. The TopAppBar
        // stays edge-to-edge — Skip is chrome and reads better aligned
        // with the right edge of the device.
        Column(
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = MaterialTheme.sizing.readableWidth)
                    .fillMaxWidth()
                    .weight(1f),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
            ) { pageIndex ->
                OnboardingPageContent(page = pages[pageIndex])
            }
            OnboardingBottomBar(
                pagerState = pagerState,
                pageCount = pages.size,
                isOnLastPage = isOnLastPage,
                onSignIn = { onEvent(OnboardingEvent.SignIn) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnboardingTopBar(
    isOnLastPage: Boolean,
    onSkip: () -> Unit,
    onBrowseFirst: () -> Unit,
) {
    TopAppBar(
        title = {},
        // The outer Column already consumes the horizontal portion of
        // safeDrawing. TopAppBar's default windowInsets adds horizontal
        // again, which double-pads on devices with non-zero side insets
        // (notch / curved edges / cutouts). Scope to top only — that's
        // the only inset bucket the outer Column doesn't already handle.
        windowInsets = TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Top),
        actions = {
            // One slot, two labels: Skip on the earlier pages, "Browse first" on the
            // last. Both go to the shell as a guest; the last page names it plainly
            // because "Sign in" sits beside it. Crossfaded so the bar doesn't reflow.
            Crossfade(
                targetState = isOnLastPage,
                animationSpec = tween(durationMillis = 200),
                label = "onboarding-exit",
            ) { last ->
                if (last) {
                    TextButton(onClick = onBrowseFirst) {
                        Text(stringResource(R.string.onboarding_browse_first))
                    }
                } else {
                    TextButton(onClick = onSkip) {
                        Text(stringResource(R.string.onboarding_skip))
                    }
                }
            }
        },
    )
}

@Composable
private fun OnboardingBottomBar(
    pagerState: PagerState,
    pageCount: Int,
    isOnLastPage: Boolean,
    onSignIn: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val currentPage = pagerState.currentPage
    // 1-indexed progress so the wavy bar reads "you're on page N of M"
    // visually — first page is one segment filled, last page fully filled.
    val progress: () -> Float = { (currentPage + 1f) / pageCount }

    // Bottom-edge safeDrawing inset only — horizontal insets are consumed
    // at the outer Column. The parent Column also handles its own top inset
    // via the TopAppBar's self-management, so no top inset is needed here.
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom),
                ).padding(
                    horizontal = MaterialTheme.spacing.s4,
                    vertical = MaterialTheme.spacing.s3,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.s3),
    ) {
        // Conditional rendering keeps the IconButton out of the
        // composition (and the a11y semantics tree) on page 0 — a
        // disabled IconButton with hidden content would otherwise leak
        // as an unlabeled button to TalkBack. The Spacer reserves the
        // same 48dp slot so the row layout doesn't reflow between
        // pages 0 and 1+.
        if (currentPage > 0) {
            IconButton(
                modifier = Modifier.size(48.dp),
                onClick = {
                    scope.launch { pagerState.animateScrollToPage(currentPage - 1) }
                },
            ) {
                NubecitaIcon(
                    name = NubecitaIconName.ArrowBack,
                    contentDescription = stringResource(R.string.onboarding_back_content_description),
                    modifier = Modifier.mirror(),
                )
            }
        } else {
            Spacer(modifier = Modifier.size(48.dp))
        }

        LinearWavyProgressIndicator(
            progress = progress,
            modifier = Modifier.weight(1f),
        )

        if (isOnLastPage) {
            ExtendedFloatingActionButton(
                onClick = onSignIn,
                icon = {
                    NubecitaIcon(
                        name = NubecitaIconName.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.mirror(),
                    )
                },
                text = { Text(stringResource(R.string.onboarding_sign_in)) },
            )
        } else {
            FloatingActionButton(
                onClick = {
                    scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                },
            ) {
                NubecitaIcon(
                    name = NubecitaIconName.ArrowForward,
                    contentDescription = stringResource(R.string.onboarding_next_content_description),
                    modifier = Modifier.mirror(),
                )
            }
        }
    }
}

@Composable
private fun OnboardingPageContent(page: OnboardingPage) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = MaterialTheme.spacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Hero: project logomark. Per the epic, we are not porting the
        // prototype's custom SVG clouds / feed-stack chips — brand mark +
        // native M3 typography do the work.
        Box(
            modifier = Modifier.size(140.dp),
            contentAlignment = Alignment.Center,
        ) {
            NubecitaLogomark(
                modifier = Modifier.size(120.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }

        Spacer(Modifier.height(MaterialTheme.spacing.s6))

        Text(
            text = stringResource(page.eyebrow).uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(MaterialTheme.spacing.s2))

        Text(
            text = stringResource(page.title),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(MaterialTheme.spacing.s3))

        Text(
            text = stringResource(page.body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(name = "First page · light", showBackground = true)
@Composable
private fun OnboardingScreenFirstPagePreview() {
    NubecitaTheme(dynamicColor = false) {
        OnboardingScreen(onEvent = {}, initialPage = 0)
    }
}

@Preview(name = "Last page · light", showBackground = true)
@Composable
private fun OnboardingScreenLastPagePreview() {
    NubecitaTheme(dynamicColor = false) {
        OnboardingScreen(onEvent = {}, initialPage = OnboardingPage.entries.lastIndex)
    }
}

@Preview(name = "Last page · dark", showBackground = true)
@Composable
private fun OnboardingScreenLastPageDarkPreview() {
    NubecitaTheme(darkTheme = true, dynamicColor = false) {
        OnboardingScreen(onEvent = {}, initialPage = OnboardingPage.entries.lastIndex)
    }
}
