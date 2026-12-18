package net.kikin.nubecita.core.common.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSerializable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.serialization.NavKeySerializer
import androidx.savedstate.compose.serialization.serializers.MutableStateSerializer

/**
 * Compose-owned multi-tab navigation state holder for `MainShell`.
 *
 * Models the Nav 3 `multiple-backstacks` recipe shape: one [NavBackStack]
 * per top-level route plus a single active-tab pointer ([topLevelKey]).
 * Sub-routes pushed via [add] land on the active tab's stack; tab switches
 * via [addTopLevel] flip the pointer without touching any stack contents,
 * so a tab that's been left and returned to picks up at the same depth.
 *
 * The "exit through home" rule (also from the recipe) governs [removeLast]:
 *
 * 1. If the active tab has sub-routes pushed, pop the top sub-route.
 * 2. Else, if the active tab is **not** the start route, switch active to
 *    the start route. The previously-active tab's stack is **not cleared**
 *    — re-selecting that tab will restore the user where they left off.
 * 3. Else (active is the start route and its stack contains only its own
 *    top-level key), there's nothing left to pop and the host should
 *    defer to system back. [removeLast] returns `false` in this case;
 *    every other case returns `true`.
 *
 * The [backStack] property is the flattened view of the keys on display. It
 * always contains the start tab's full stack, and — when the active tab is
 * not the start route — appends the active tab's full stack on top.
 * Equivalent to the recipe's "stacks in use" concatenation; populated by the
 * mutation methods so Compose snapshot observation sees the correct value.
 *
 * The inner `NavDisplay` does **not** take [backStack] directly. It takes
 * [rememberDecoratedEntries], which yields the same sequence as decorated
 * entries while keeping every tab's entry state (ViewModels, saved state)
 * alive for the tabs that are currently off screen.
 *
 * # Construction & lifecycle
 *
 * Use [rememberMainShellNavState] inside `MainShell`'s composable body.
 * The factory wires [topLevelKey] persistence via `rememberSerializable`
 * and per-tab stacks via `rememberNavBackStack`, so configuration change
 * and process death restore prior state.
 *
 * The class is intentionally **not** `@Inject`-able. It is created in a
 * Composable, lives for the lifetime of the `Main` `NavEntry`, and is GC'd
 * when `Main` leaves the outer back stack (e.g., post-logout). ViewModels
 * MUST NOT receive a [MainShellNavState] — tab-internal navigation flows
 * through `UiEffect.Navigate(target)` collected by the screen Composable,
 * which then calls [add] on the state held by [LocalMainShellNavState].
 *
 * # Direct construction (tests only)
 *
 * The primary constructor is public so unit tests can construct an
 * instance without a Composable harness — pass `mutableStateOf(startRoute)`
 * for [topLevelKeyState] and `NavBackStack(key)` per top-level route in
 * [backStacks]. Production code SHOULD always go through
 * [rememberMainShellNavState].
 *
 * # Push guard
 *
 * [add] and [replaceTop] ask [pushGuard] before pushing, so a guest's push of
 * a private route starts sign-in instead of opening it. [addTopLevel] never
 * asks: switching tabs is never blocked, and a private tab root shows its
 * sign-in prompt in place.
 *
 * @property startRoute The top-level route the user always exits through.
 *   Must appear as a key in [backStacks].
 * @property topLevelKey The active tab. Mutating switches tabs.
 * @property backStack Flattened view fed to `NavDisplay`.
 */
class MainShellNavState(
    val startRoute: NavKey,
    topLevelKeyState: MutableState<NavKey>,
    private val backStacks: Map<NavKey, NavBackStack<NavKey>>,
    private val results: SnapshotStateMap<String, Any?> = mutableStateMapOf(),
    private val pushGuard: PushGuard = PushGuard.AllowAll,
) {
    init {
        require(startRoute in backStacks.keys) {
            "startRoute=$startRoute must be one of the top-level routes (got keys=${backStacks.keys})."
        }
        require(topLevelKeyState.value in backStacks.keys) {
            "topLevelKey=${topLevelKeyState.value} must be one of the top-level routes " +
                "(got keys=${backStacks.keys})."
        }
    }

    var topLevelKey: NavKey by topLevelKeyState
        private set

    private val _backStack: SnapshotStateList<NavKey> =
        mutableStateListOf<NavKey>().also { list ->
            list.addAll(backStacks.getValue(startRoute))
            if (topLevelKeyState.value != startRoute) {
                list.addAll(backStacks.getValue(topLevelKeyState.value))
            }
        }

    /**
     * The flattened view of the start tab's stack followed by the active
     * tab's stack (when the active tab isn't the start route). Suitable
     * for passing directly to `NavDisplay.backStack`.
     */
    val backStack: SnapshotStateList<NavKey>
        get() = _backStack

    /**
     * Switch the active tab to [key]. The outgoing tab's stack is
     * preserved — re-selecting it later restores its prior depth.
     *
     * @throws IllegalArgumentException if [key] is not one of the
     *   top-level routes this state holder was constructed with.
     */
    fun addTopLevel(key: NavKey) {
        require(key in backStacks.keys) {
            "addTopLevel($key) is not a known top-level route. Known: ${backStacks.keys}."
        }
        topLevelKey = key
        _backStack.rebuild()
    }

    /**
     * Push [key] onto the active tab's stack. Used for sub-route
     * navigation (e.g., a Profile pushed onto the Feed tab from a tap on
     * an author handle).
     *
     * **Single-top semantics.** Calling `add(key)` when [key] structurally
     * equals the current top of the active tab's stack is a silent no-op:
     * the stack is unchanged and [backStack] is not rebuilt. This prevents
     * the "tap-post-on-PostDetail-stacks-N-copies" bug — the user can
     * keep tapping the focused post on PostDetail without accumulating
     * duplicate `PostDetailRoute` entries. The guard only looks at the
     * top of the active tab's stack; pushing a key that appears earlier
     * in the stack but isn't on top is still a real push (e.g., from
     * `PostDetail(B)` whose parent thread shows `PostDetail(A)`'s root
     * link, tapping that link genuinely re-enters `A` so the user can see
     * it as a focused post, even if `A` is below `B` in the stack).
     *
     * Relies on every [NavKey] in this project being a `@Serializable
     * data class` / `data object`, so `==` is structural across instances.
     *
     * Worked examples (active tab stack top → bottom):
     * | Before | `add(X)` | After |
     * |---|---|---|
     * | `[Y]` | push | `[Y, X]` |
     * | `[Y, X]` | push | `[Y, X]` (no-op) |
     * | `[X]` | push | `[X]` (no-op; tab home == target) |
     * | `[X, Y]` | push | `[X, Y, X]` (X is in stack but not on top) |
     */
    fun add(key: NavKey) {
        val stack = backStacks.getValue(topLevelKey)
        if (stack.lastOrNull() == key) return
        if (!pushGuard.mayPush(key, TargetStack.Shell)) return
        stack.add(key)
        _backStack.rebuild()
    }

    /**
     * Replace the current top of the active tab's back stack with [key]:
     * push [key], then remove the entry beneath it — in one snapshot block,
     * so NavDisplay renders a single forward transition (no intermediate
     * frame, no flicker) and Back skips the replaced route. If the active
     * tab is at its home (single entry), this degrades to a plain push so
     * the tab root is never dropped.
     *
     * **Single-top no-op.** Mirrors [add]: replacing the current top with a
     * structurally-equal key is a silent no-op (replacing X with X changes
     * nothing). Without this guard, `replaceTop(currentTop)` at tab home
     * would push a duplicate root (`[Chats] -> [Chats, Chats]`), leaving an
     * extra back-stack entry.
     */
    fun replaceTop(key: NavKey) {
        val stack = backStacks.getValue(topLevelKey)
        if (stack.lastOrNull() == key) return
        if (!pushGuard.mayPush(key, TargetStack.Shell)) return
        stack.add(key)
        // Drop the entry beneath the just-pushed top, but never the tab root (index 0).
        // Picker case: [root, picker] → add → [root, picker, key] (size 3)
        //              → removeAt(1) → [root, key]
        // Tab home:    [root] → add → [root, key] (size 2) → no drop (keeps root)
        if (stack.size >= 3) {
            stack.removeAt(stack.size - 2)
        }
        _backStack.rebuild()
    }

    /**
     * Pop per the "exit through home" rule (see class kdoc).
     *
     * @return `true` if a pop or tab switch occurred; `false` if the
     *   stack was already at the start tab's home and the host should
     *   defer to the system back handler.
     */
    fun removeLast(): Boolean {
        val activeStack = backStacks.getValue(topLevelKey)
        return when {
            // Sub-route on the active tab → pop within the tab.
            activeStack.size > 1 -> {
                activeStack.removeAt(activeStack.size - 1)
                _backStack.rebuild()
                true
            }
            // At a non-start top-level → switch back to the start tab.
            // The non-start tab's stack is NOT cleared; re-entry restores it.
            topLevelKey != startRoute -> {
                topLevelKey = startRoute
                _backStack.rebuild()
                true
            }
            // At the start tab's home → nothing left to pop.
            else -> false
        }
    }

    /**
     * The decorated [NavEntry] list for `NavDisplay(entries = …)`, in the same
     * order as [backStack]: the start tab's entries, then the active tab's when
     * it isn't the start route.
     *
     * Every tab's stack is decorated on **every** composition, not only the
     * stacks currently displayed. Navigation 3 clears an entry's decorator state
     * (its `ViewModelStore` and `rememberSaveable` values) once its key is gone
     * from the list being decorated, so decorating just the flattened
     * [backStack] wiped a tab's screens each time the user left it — the keys
     * came back on return, the ViewModels and scroll positions did not
     * (nubecita-owmt.2). Decorating per tab keeps that state for as long as the
     * entry is on its own tab's stack, and still clears it on a real pop.
     *
     * Sub-route entries are re-keyed so that every entry on display has its own
     * `contentKey` (see [scopedEntries]). Navigation 3 treats entries that share
     * a `contentKey` as the same content, so without this the same route open on
     * two tabs — or twice on one tab, which [add] allows as `[X, Y, X]` — was one
     * screen with one ViewModel and one scroll position (nubecita-owmt.4).
     *
     * [entryDecorators] is invoked once per tab, inside a `key(tab)` group, so
     * each tab gets its own decorator instances. Return freshly `remember`ed
     * decorators from it.
     *
     * [contentGate] wraps every entry's content, tab roots included, inside the
     * decorators: it decides per key whether the real content is composed at all.
     * `MainShell` uses it to show a guest the sign-in prompt in place of a private
     * screen, so that screen's ViewModel is never created. It is not a
     * `NavEntryDecorator` because a decorator cannot see the entry's key
     * (`NavEntry.key` is private). Pass a remembered instance: a new one rebuilds
     * every entry, which is also how a changed [EntryContentGate.metadata]
     * reaches them.
     */
    @Composable
    fun rememberDecoratedEntries(
        entryProvider: (NavKey) -> NavEntry<NavKey>,
        entryDecorators: @Composable () -> List<NavEntryDecorator<NavKey>>,
        contentGate: EntryContentGate = EntryContentGate.PassThrough,
    ): List<NavEntry<NavKey>> {
        val decoratedByTab =
            backStacks.mapValues { (tab, stack) ->
                key(tab) {
                    val keys = stack.toList()
                    val scoped =
                        remember(keys, entryProvider, contentGate) { scopedEntries(keys, entryProvider, contentGate) }
                    rememberDecoratedNavEntries(
                        entries = scoped,
                        entryDecorators = entryDecorators(),
                    )
                }
            }
        val active = topLevelKey
        return if (active == startRoute) {
            decoratedByTab.getValue(startRoute)
        } else {
            decoratedByTab.getValue(startRoute) + decoratedByTab.getValue(active)
        }
    }

    // `results` holds one-shot values handed from a popped sub-route back to the destination
    // beneath it (the Nav3 analog of Nav2's SavedStateHandle results). Snapshot-backed so a
    // consumer that reads via peekResult recomposes when a value appears. NOT an event bus: a
    // value is keyed for a specific consumer and read exactly once.

    /**
     * Stash a one-shot [value] for a returning consumer keyed by [key]; overwrites any prior.
     *
     * [rememberMainShellNavState] saves pending results with the rest of the navigation
     * state, so a result set just before the process is killed is still delivered after
     * restore. That only works for values a `Bundle` can hold — primitives, `String`,
     * `Parcelable`, `java.io.Serializable`. Anything else is dropped at save time (the
     * rest of the state still saves); keep results to small plain values.
     */
    fun setResult(
        key: String,
        value: Any?,
    ) {
        results[key] = value
    }

    /** Snapshot-observed read WITHOUT clearing — lets a consumer recompose when a result appears. */
    fun peekResult(key: String): Any? = results[key]

    /** Read and clear a one-shot result; null if none. */
    fun consumeResult(key: String): Any? = results.remove(key)

    /**
     * Repopulate [_backStack] from the current [topLevelKey] + [backStacks]
     * map, mirroring the recipe's "stacks in use" rule: the start tab's
     * stack first, plus the active tab's stack on top when active isn't
     * the start route.
     */
    private fun SnapshotStateList<NavKey>.rebuild() {
        clear()
        addAll(backStacks.getValue(startRoute))
        if (topLevelKey != startRoute) {
            addAll(backStacks.getValue(topLevelKey))
        }
    }
}

/**
 * Compose-scoped factory for [MainShellNavState] that wires up
 * configuration-change and process-death persistence:
 *
 * - [topLevelKey][MainShellNavState.topLevelKey] is backed by a
 *   `rememberSerializable(MutableStateSerializer(NavKeySerializer()))`
 *   so the active tab survives `saveInstanceState → recreate()`.
 * - Per-tab back stacks are created via `rememberNavBackStack(key)`, so
 *   each tab's stack contents survive too.
 * - Pending one-shot results (see [MainShellNavState.setResult]) are saved
 *   alongside, so a result is not lost if the process dies before its
 *   consumer reads it.
 *
 * Call from inside `MainShell`'s composable body. Do not call from a
 * `ViewModel` or any non-Composable context.
 *
 * @param startRoute The top-level route the user always exits through.
 *   Must appear in [topLevelRoutes].
 * @param topLevelRoutes The ordered list of top-level routes the shell
 *   manages. **Iteration order is load-bearing**: this factory issues one
 *   `rememberNavBackStack(key)` call per element in order, and Compose
 *   keys those `remember` slots by composer position. A reordered list
 *   across recompositions would re-associate persisted stacks with the
 *   wrong keys. List was chosen over `Set` so the contract is enforced
 *   by the type system. Must contain unique keys (enforced via require)
 *   and must include [startRoute].
 * @param pushGuard Asked before [MainShellNavState.add] and
 *   [MainShellNavState.replaceTop] push. Pass a remembered instance.
 */
@Composable
fun rememberMainShellNavState(
    startRoute: NavKey,
    topLevelRoutes: List<NavKey>,
    pushGuard: PushGuard = PushGuard.AllowAll,
): MainShellNavState {
    require(startRoute in topLevelRoutes) {
        "startRoute=$startRoute must be in topLevelRoutes=$topLevelRoutes."
    }
    require(topLevelRoutes.toSet().size == topLevelRoutes.size) {
        "topLevelRoutes must contain unique keys (got $topLevelRoutes)."
    }

    val topLevelKeyState =
        rememberSerializable(
            startRoute,
            topLevelRoutes,
            serializer = MutableStateSerializer(NavKeySerializer()),
        ) {
            mutableStateOf(startRoute)
        }

    // `rememberNavBackStack` is itself `rememberSerializable`-backed, so each
    // tab's stack survives process death independently.
    val backStacks: Map<NavKey, NavBackStack<NavKey>> =
        topLevelRoutes.associateWith { key -> rememberNavBackStack(key) }

    val results = rememberSaveable(saver = ResultsSaver) { mutableStateMapOf() }

    // The holder must outlive a new guard instance: rebuilding it would drop
    // every tab's stack. It keeps one guard that asks whichever was passed last.
    val currentPushGuard by rememberUpdatedState(pushGuard)
    val forwardingGuard = remember { PushGuard { key, stack -> currentPushGuard.mayPush(key, stack) } }

    return remember(startRoute, topLevelRoutes) {
        MainShellNavState(
            startRoute = startRoute,
            topLevelKeyState = topLevelKeyState,
            backStacks = backStacks,
            results = results,
            pushGuard = forwardingGuard,
        )
    }
}

/**
 * Saves the pending one-shot results map. Entries whose value the platform
 * cannot save are left out instead of failing the whole save.
 */
private val ResultsSaver: Saver<SnapshotStateMap<String, Any?>, HashMap<String, Any?>> =
    Saver(
        save = { results ->
            HashMap<String, Any?>().apply {
                results.forEach { (key, value) -> if (value == null || canBeSaved(value)) put(key, value) }
            }
        },
        restore = { saved -> mutableStateMapOf<String, Any?>().apply { putAll(saved) } },
    )

/**
 * Builds one tab's [NavEntry] list from its stack [keys], giving every
 * sub-route a `contentKey` that is unique across the whole shell.
 *
 * - The tab root (index 0) keeps the `contentKey` its `entry<…>` registration
 *   produced. Top-level keys are unique by construction, and
 *   `ActiveTabScopedSceneStrategy` finds the active tab's segment by that key.
 * - Every other entry gets `<own contentKey>|tab=<root contentKey>|n=<occurrence>`,
 *   where `occurrence` counts earlier equal keys among the tab's sub-routes.
 *   The tab part separates the same route on two tabs; the occurrence part
 *   separates `[X, Y, X]` on one tab.
 *
 * The occurrence index, rather than the stack position, keeps a key stable
 * when [MainShellNavState.replaceTop] removes the entry beneath it. The result
 * is a `String` built only from the stack contents, so it is saveable and comes
 * out identical after process death.
 */
internal fun scopedEntries(
    keys: List<NavKey>,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    contentGate: EntryContentGate = EntryContentGate.PassThrough,
): List<NavEntry<NavKey>> {
    if (keys.isEmpty()) return emptyList()
    val root = entryProvider(keys.first())
    val seen = HashMap<NavKey, Int>()
    return keys.mapIndexed { index, key ->
        if (index == 0) {
            if (contentGate === EntryContentGate.PassThrough) {
                root
            } else {
                NavEntry(key = key, contentKey = root.contentKey, metadata = contentGate.metadata(key, root.metadata)) {
                    contentGate.Content(key) { root.Content() }
                }
            }
        } else {
            val entry = entryProvider(key)
            val occurrence = seen.getOrElse(key) { 0 }
            seen[key] = occurrence + 1
            NavEntry(
                key = key,
                contentKey = "${entry.contentKey}|tab=${root.contentKey}|n=$occurrence",
                metadata = contentGate.metadata(key, entry.metadata),
            ) {
                contentGate.Content(key) { entry.Content() }
            }
        }
    }
}

/**
 * Decides, per route, what an entry of `MainShell`'s inner `NavDisplay` shows:
 * its real content, by calling `content`, or something in its place. See
 * [MainShellNavState.rememberDecoratedEntries].
 */
fun interface EntryContentGate {
    @Composable
    fun Content(
        key: NavKey,
        content: @Composable () -> Unit,
    )

    /**
     * The metadata the entry for [key] is built with: [metadata], the route's
     * own, unless [Content] shows something else in its place that should not
     * be laid out like the route (in a list pane beside a detail placeholder,
     * say). Read when the entries are built, so a gate whose answer changes
     * must be a new instance.
     */
    fun metadata(
        key: NavKey,
        metadata: Map<String, Any>,
    ): Map<String, Any> = metadata

    companion object {
        /** Always the real content. */
        val PassThrough: EntryContentGate = EntryContentGate { _, content -> content() }
    }
}
