package net.kikin.nubecita.core.analytics

import net.kikin.nubecita.core.analytics.AnalyticsValue.BoolVal
import net.kikin.nubecita.core.analytics.AnalyticsValue.LongVal
import net.kikin.nubecita.core.analytics.AnalyticsValue.Str
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * Pins each v1 [AnalyticsEvent] / [UserProperty] / [AnalyticsScreen] to its
 * exact neutral wire name + params. A typo in a wire name (which would split
 * the metric in GA4) fails here. Every param value is an enum-derived [Str] or
 * a [BoolVal] — never a free-form string — which is the structural PII defense.
 */
class AnalyticsModelTest {
    @Test
    fun `onboarding welcome events carry their counts and step`() {
        val completed = OnboardingWelcomeCompleted(interestsCount = 3, followedCount = 5, pinnedCount = 1, followedNubecita = true)
        assertEquals("onboarding_welcome_completed", completed.name)
        assertEquals(
            mapOf(
                "interests_count" to LongVal(3),
                "followed_count" to LongVal(5),
                "pinned_count" to LongVal(1),
                "followed_nubecita" to BoolVal(true),
            ),
            completed.params,
        )
        AnalyticsValidator.requireValid(completed)

        val skipped = OnboardingWelcomeSkipped(OnboardingStep.Follow)
        assertEquals("onboarding_welcome_skipped", skipped.name)
        assertEquals(mapOf("step" to Str("follow")), skipped.params)
        AnalyticsValidator.requireValid(skipped)
        assertEquals(listOf("welcome", "interests", "follow", "feeds"), OnboardingStep.entries.map { it.wire })

        AnalyticsValidator.requireValid(OnboardingWelcomeShown)
        assertEquals("onboarding_welcome_shown", OnboardingWelcomeShown.name)
    }

    @Test
    fun `sign_in_prompt carries the trigger and the screen it was on`() {
        val prompt = SignInPromptShown(trigger = "like", surface = "feed")
        assertEquals("sign_in_prompt", prompt.name)
        assertEquals(mapOf("trigger" to Str("like"), "source_surface" to Str("feed")), prompt.params)
        AnalyticsValidator.requireValid(prompt)
    }

    @Test
    fun `the login events carry the trigger only when a prompt started them`() {
        val launched = LoginRedirectLaunched(AuthFlow.SignIn, trigger = "tab_chats")
        assertEquals(mapOf("auth_flow" to Str("sign_in"), "trigger" to Str("tab_chats")), launched.params)
        assertEquals(mapOf("auth_flow" to Str("sign_in")), LoginRedirectLaunched(AuthFlow.SignIn).params)
        AnalyticsValidator.requireValid(launched)

        val returned = LoginRedirectReturned(OAuthRedirectKind.AppLink, AuthFlow.SignIn, trigger = "tab_chats")
        assertEquals(Str("tab_chats"), returned.params["trigger"])
        assertFalse("trigger" in LoginRedirectReturned(OAuthRedirectKind.AppLink, AuthFlow.SignIn).params)
        AnalyticsValidator.requireValid(returned)

        val login = Login(flow = AuthFlow.SignUp, trigger = "follow")
        assertEquals(Str("follow"), login.params["trigger"])
        assertFalse("trigger" in Login(flow = AuthFlow.SignUp).params)
        AnalyticsValidator.requireValid(login)
    }

    @Test
    fun `session_state says guest or signed in`() {
        assertEquals("session_state", SessionStateProperty(isGuest = true).name)
        assertEquals("guest", SessionStateProperty(isGuest = true).value)
        assertEquals("signed_in", SessionStateProperty(isGuest = false).value)
        AnalyticsValidator.requireValid(SessionStateProperty(isGuest = true))
    }

    @Test
    fun `login maps to recommended event with oauth method`() {
        val event = Login(flow = AuthFlow.SignIn)
        assertEquals("login", event.name)
        assertEquals(mapOf("method" to Str("oauth"), "client_auth" to Str("unknown"), "auth_flow" to Str("sign_in")), event.params)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `login records how the client was registered for the new session`() {
        assertEquals(Str("public"), Login(clientAuth = ClientAuthRegime.Public, flow = AuthFlow.SignIn).params["client_auth"])
        assertEquals(Str("confidential"), Login(clientAuth = ClientAuthRegime.Confidential, flow = AuthFlow.SignIn).params["client_auth"])
    }

    @Test
    fun `every login funnel event says whether it is a sign-in or a sign-up`() {
        val events =
            listOf(
                LoginRedirectLaunched(AuthFlow.SignUp),
                LoginRedirectReturned(OAuthRedirectKind.AppLink, AuthFlow.SignUp),
                Login(flow = AuthFlow.SignUp),
                LoginFailed(reason = LoginErrorReason.Network, stage = LoginStage.Begin, flow = AuthFlow.SignUp),
            )
        events.forEach { event ->
            assertEquals(Str("sign_up"), event.params["auth_flow"], event.name)
            AnalyticsValidator.requireValid(event)
        }
        assertEquals(listOf("sign_in", "sign_up", "unknown"), AuthFlow.entries.map { it.wire })
    }

    @Test
    fun `sign_up maps to the recommended event with the oauth method`() {
        val event = SignUp()
        assertEquals("sign_up", event.name)
        assertEquals(mapOf("method" to Str("oauth")), event.params)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `a session stuck without identity reports which parts are present, never the values`() {
        val event = SessionIdentityMissing(didPresent = true, handlePresent = false, pdsPresent = false)
        assertEquals("session_identity_missing", event.name)
        assertEquals(
            mapOf("did_present" to BoolVal(true), "handle_present" to BoolVal(false), "pds_present" to BoolVal(false)),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `a sign-in refused for device verification has its own login_error reason`() {
        val event = LoginFailed(reason = LoginErrorReason.DeviceVerification, stage = LoginStage.Begin, flow = AuthFlow.SignIn)
        assertEquals(Str("device_verification"), event.params["reason"])
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `login_error carries reason and stage but never the handle`() {
        val event = LoginFailed(reason = LoginErrorReason.Network, stage = LoginStage.Complete, flow = AuthFlow.SignIn)
        assertEquals("login_error", event.name)
        assertEquals(
            mapOf(
                "reason" to Str("network"),
                "stage" to Str("complete"),
                "auth_flow" to Str("sign_in"),
            ),
            event.params,
        )
        assertEquals("handle_not_found", LoginErrorReason.HandleNotFound.wire)
        assertEquals("unexpected", LoginErrorReason.Unexpected.wire)
        assertEquals("begin", LoginStage.Begin.wire)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `view_feed carries the feed type enum`() {
        val event = ViewFeed(FeedType.Following)
        assertEquals("view_feed", event.name)
        assertEquals(mapOf("feed_type" to Str("following")), event.params)
    }

    @Test
    fun `interact_post carries action and source surface`() {
        val event = InteractPost(action = PostAction.Like, surface = PostSurface.Feed)
        assertEquals("interact_post", event.name)
        assertEquals(
            mapOf(
                "action_type" to Str("like"),
                "source_surface" to Str("feed"),
            ),
            event.params,
        )
    }

    @Test
    fun `create_post carries structural booleans and the thread size bucket`() {
        val event = CreatePost(hasMedia = true, isReply = false, isQuote = true, hasExternal = true, postCount = 3)
        assertEquals("create_post", event.name)
        assertEquals(
            mapOf(
                "has_media" to BoolVal(true),
                "is_reply" to BoolVal(false),
                "is_quote" to BoolVal(true),
                "has_external" to BoolVal(true),
                "thread_posts" to Str("2-3"),
            ),
            event.params,
        )
    }

    @Test
    fun `thread_posts buckets a publish's post count`() {
        val expected = mapOf(0 to "1", 1 to "1", 2 to "2-3", 3 to "2-3", 4 to "4-9", 9 to "4-9", 10 to "10+", 25 to "10+")
        expected.forEach { (count, bucket) -> assertEquals(bucket, bucketThreadPosts(count), "count $count") }
    }

    @Test
    fun `search_perform carries scope and from_recent but never the query`() {
        val event = SearchPerform(scope = SearchScope.People, fromRecent = true)
        assertEquals("search_perform", event.name)
        assertEquals(
            mapOf(
                "search_scope" to Str("people"),
                "from_recent" to BoolVal(true),
            ),
            event.params,
        )
    }

    @Test
    fun `theme user property maps to wire name and value`() {
        val property = Theme(ThemePreference.Dark)
        assertEquals("theme_preference", property.name)
        assertEquals("dark", property.value)
    }

    @Test
    fun `self hosted user property is a bare boolean, never the host`() {
        assertEquals("is_self_hosted", SelfHosted(true).name)
        assertEquals("true", SelfHosted(true).value)
        assertEquals("false", SelfHosted(false).value)
    }

    @Test
    fun `notifications enabled user property maps to wire name and value`() {
        assertEquals("notifications_enabled", NotificationsEnabled(true).name)
        assertEquals("true", NotificationsEnabled(true).value)
    }

    @Test
    fun `paywall funnel events map to their wire names and params`() {
        assertEquals("paywall_viewed", PaywallViewed(PaywallSource.Pip).name)
        assertEquals(mapOf("source_surface" to Str("pip")), PaywallViewed(PaywallSource.Pip).params)
        assertEquals("settings", PaywallSource.Settings.wire)
        assertEquals("supporter_badge", PaywallSource.SupporterBadge.wire)

        assertEquals("paywall_plan_selected", PaywallPlanSelected(PaywallPlan.Annual).name)
        assertEquals(mapOf("plan" to Str("annual")), PaywallPlanSelected(PaywallPlan.Annual).params)
        assertEquals(mapOf("plan" to Str("lifetime")), PaywallPlanSelected(PaywallPlan.Lifetime).params)

        assertEquals("paywall_checkout_started", PaywallCheckoutStarted(PaywallPlan.Monthly).name)
        assertEquals(mapOf("plan" to Str("monthly")), PaywallCheckoutStarted(PaywallPlan.Monthly).params)

        assertEquals("paywall_purchase_cancelled", PaywallPurchaseCancelled.name)
        assertEquals("paywall_purchase_error", PaywallPurchaseError.name)

        assertEquals("paywall_restore", PaywallRestore(RestoreOutcome.Restored).name)
        assertEquals(mapOf("outcome" to Str("restored")), PaywallRestore(RestoreOutcome.Restored).params)
        assertEquals(mapOf("outcome" to Str("nothing")), PaywallRestore(RestoreOutcome.Nothing).params)
        assertEquals(mapOf("outcome" to Str("error")), PaywallRestore(RestoreOutcome.Error).params)
    }

    @Test
    fun `video_play carries surface and autoplay but never the clip`() {
        val event = VideoPlay(surface = VideoSurface.Feed, autoplay = true)
        assertEquals("video_play", event.name)
        assertEquals(
            mapOf(
                "source_surface" to Str("feed"),
                "autoplay" to BoolVal(true),
            ),
            event.params,
        )
        assertEquals("video_player", VideoSurface.VideoPlayer.wire)
    }

    @Test
    fun `video_playback_stats carries quality metrics, PII-free`() {
        val event =
            VideoPlaybackStats(
                surface = VideoSurface.VerticalFeed,
                timeToFirstFrameMs = 320,
                rebufferCount = 2,
                rebufferMs = 450,
                playMs = 8000,
            )
        assertEquals("video_playback_stats", event.name)
        assertEquals(
            mapOf(
                "source_surface" to Str("vertical_feed"),
                "ttff_ms" to LongVal(320),
                "rebuffer_count" to LongVal(2),
                "rebuffer_ms" to LongVal(450),
                "play_ms" to LongVal(8000),
            ),
            event.params,
        )
    }

    @Test
    fun `video_playback_error carries the numeric media3 code`() {
        val event = VideoPlaybackError(surface = VideoSurface.VerticalFeed, errorCode = 4001)
        assertEquals("video_playback_error", event.name)
        assertEquals(
            mapOf(
                "source_surface" to Str("vertical_feed"),
                "error_code" to LongVal(4001),
            ),
            event.params,
        )
    }

    @Test
    fun `pip_attempt carries the entered vs upsell outcome`() {
        assertEquals("pip_attempt", PipAttempt(PipOutcome.Entered).name)
        assertEquals(mapOf("pip_outcome" to Str("entered")), PipAttempt(PipOutcome.Entered).params)
        assertEquals(mapOf("pip_outcome" to Str("upsell")), PipAttempt(PipOutcome.Upsell).params)
    }

    @Test
    fun `is_pro user property is a bare boolean`() {
        assertEquals("is_pro", IsPro(true).name)
        assertEquals("true", IsPro(true).value)
        assertEquals("false", IsPro(false).value)
    }

    @Test
    fun `all paywall events and the is_pro property pass GA4 validation`() {
        val events =
            listOf(
                PaywallViewed(PaywallSource.Pip),
                PaywallPlanSelected(PaywallPlan.Annual),
                PaywallCheckoutStarted(PaywallPlan.Annual),
                PaywallPurchaseCancelled,
                PaywallPurchaseError,
                PaywallRestore(RestoreOutcome.Restored),
                VideoPlay(VideoSurface.Feed, autoplay = true),
                VideoPlaybackStats(VideoSurface.VerticalFeed, 320, 2, 450, 8000),
                VideoPlaybackError(VideoSurface.VerticalFeed, 4001),
                PipAttempt(PipOutcome.Upsell),
            )
        events.forEach { AnalyticsValidator.requireValid(it) }
        AnalyticsValidator.requireValid(IsPro(true))
    }

    @Test
    fun `token_refresh carries caller outcome and foreground and passes GA4 validation`() {
        val event =
            TokenRefresh(
                caller = TokenRefreshCaller.DmPoll,
                outcome = TokenRefreshOutcome.LostResponse,
                foreground = false,
            )
        assertEquals("token_refresh", event.name)
        assertEquals(
            mapOf(
                "refresh_caller" to Str("dm_poll"),
                "outcome" to Str("lost_response"),
                "foreground" to BoolVal(false),
                "token_path" to Str("direct"),
                "client_auth" to Str("unknown"),
                "replayed" to BoolVal(false),
                "issuer_kind" to Str("unknown"),
            ),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `token_refresh carries the route, client registration, replay and issuer kind`() {
        val event =
            TokenRefresh(
                caller = TokenRefreshCaller.Untagged,
                outcome = TokenRefreshOutcome.MediatorError,
                foreground = true,
                path = TokenRequestPath.Mediated,
                clientAuth = ClientAuthRegime.Confidential,
                replayed = true,
                issuer = IssuerKind.Other,
            )
        assertEquals(Str("mediator_error"), event.params["outcome"])
        assertEquals(Str("mediated"), event.params["token_path"])
        assertEquals(Str("confidential"), event.params["client_auth"])
        assertEquals(BoolVal(true), event.params["replayed"])
        assertEquals(Str("other"), event.params["issuer_kind"])
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `the route and registration wire values are pinned, because saved GA4 filters depend on them`() {
        assertEquals(listOf("mediated", "direct", "direct_fallback"), TokenRequestPath.entries.map { it.wire })
        assertEquals(listOf("public", "confidential", "unknown"), ClientAuthRegime.entries.map { it.wire })
        assertEquals(listOf("bsky_social", "other", "unknown"), IssuerKind.entries.map { it.wire })
    }

    @Test
    fun `a reported registration maps to its regime and anything else is unknown`() {
        assertEquals(ClientAuthRegime.Public, ClientAuthRegime.fromAuthMethod("none"))
        assertEquals(ClientAuthRegime.Confidential, ClientAuthRegime.fromAuthMethod("private_key_jwt"))
        assertEquals(ClientAuthRegime.Unknown, ClientAuthRegime.fromAuthMethod(null))
        assertEquals(ClientAuthRegime.Unknown, ClientAuthRegime.fromAuthMethod("unknown"))
        assertEquals(ClientAuthRegime.Unknown, ClientAuthRegime.fromAuthMethod("client_secret_post"))
    }

    @Test
    fun `an issuer is only ever bsky_social, other or unknown`() {
        assertEquals(IssuerKind.BskySocial, IssuerKind.ofHost("bsky.social"))
        assertEquals(IssuerKind.BskySocial, IssuerKind.ofHost("BSKY.social"))
        assertEquals(IssuerKind.Other, IssuerKind.ofHost("pds.alice.example"))
        assertEquals(IssuerKind.Other, IssuerKind.ofHost("evil-bsky.social"))
        assertEquals(IssuerKind.Unknown, IssuerKind.ofHost(null))
        assertEquals(IssuerKind.Unknown, IssuerKind.ofHost(" "))
    }

    @Test
    fun `session_cleared carries the clearing refresh's route and registration when known`() {
        val bare = SessionCleared(reason = SessionClearReason.entries.first(), daysSinceLogin = null)
        assertEquals(setOf("reason"), bare.params.keys)

        val event =
            SessionCleared(
                reason = SessionClearReason.entries.first(),
                daysSinceLogin = 20,
                tokenPath = TokenRequestPath.Mediated,
                clientAuth = ClientAuthRegime.Confidential,
            )
        assertEquals(Str("mediated"), event.params["token_path"])
        assertEquals(Str("confidential"), event.params["client_auth"])
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `token_refresh and session_cleared carry why the server said no, only when it did`() {
        val accepted = TokenRefresh(TokenRefreshCaller.DmPoll, TokenRefreshOutcome.Ok, foreground = true)
        assertFalse("error_detail" in accepted.params)

        val rejected =
            TokenRefresh(
                caller = TokenRefreshCaller.DmPoll,
                outcome = TokenRefreshOutcome.Rejected,
                foreground = false,
                errorDetail = RefreshErrorDetail.DpopProofReplayed,
            )
        assertEquals(Str("dpop_proof_replayed"), rejected.params["error_detail"])
        AnalyticsValidator.requireValid(rejected)

        val cleared =
            SessionCleared(
                reason = SessionClearReason.InvalidGrant,
                daysSinceLogin = 3,
                errorDetail = RefreshErrorDetail.RefreshTokenReplayed,
            )
        assertEquals(Str("refresh_token_replayed"), cleared.params["error_detail"])
        AnalyticsValidator.requireValid(cleared)
    }

    @Test
    fun `the error detail wire values are pinned`() {
        // Saved GA4 filters match on these strings; a rename silently empties them.
        assertEquals(
            listOf(
                "refresh_token_replayed",
                "session_expired",
                "refresh_token_expired",
                "dpop_proof_replayed",
                "dpop_proof_unverified",
                "dpop_proof_other",
                "dpop_key_binding",
                "other",
                "none",
            ),
            RefreshErrorDetail.entries.map { it.wire },
        )
    }

    @Test
    fun `token_refresh tags a harness-staged event so it can be filtered out of the real stream`() {
        // The whole point of the value is that a GA4 / Crashlytics filter can
        // separate staged dead-refresh markers from real ones. Pin the wire
        // string: a rename here silently breaks every saved filter.
        val event =
            TokenRefresh(
                caller = TokenRefreshCaller.Harness,
                outcome = TokenRefreshOutcome.ProcessDied,
                foreground = false,
            )
        assertEquals(Str("harness"), event.params["refresh_caller"])
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `notification_tap carries source and type and passes GA4 validation`() {
        val event = NotificationTap(source = NotificationSource.DmPoll, type = NotificationType.Message)
        assertEquals("notification_tap", event.name)
        assertEquals(
            mapOf("notification_source" to Str("dm_poll"), "notification_type" to Str("message")),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `notification tap extras round-trip and reject unknown sources`() {
        assertEquals(
            NotificationTap(NotificationSource.Push, NotificationType.Reply),
            NotificationTapExtras.parse("push", "reply"),
        )
        assertEquals(
            NotificationTap(NotificationSource.Push, NotificationType.Other),
            NotificationTapExtras.parse("push", "something-new"),
        )
        assertEquals(null, NotificationTapExtras.parse(null, "reply"))
        assertEquals(null, NotificationTapExtras.parse("forged", "reply"))
    }

    @Test
    fun `dm events carry only bucketed params and pass GA4 validation`() {
        val send = DmSend(kind = ConvoKind.Group, outcome = DmSendOutcome.Failed, isReply = true, isRetry = false)
        assertEquals("dm_send", send.name)
        assertEquals(
            mapOf(
                "convo_kind" to Str("group"),
                "outcome" to Str("failed"),
                "is_reply" to BoolVal(true),
                "is_retry" to BoolVal(false),
            ),
            send.params,
        )
        assertEquals(
            false,
            "convo_kind" in DmSend(kind = null, outcome = DmSendOutcome.Sent, isReply = false, isRetry = true).params,
        )
        assertEquals(mapOf("action_type" to Str("remove")), DmReaction(ReactionAction.Remove).params)
        assertEquals(mapOf("outcome" to Str("requested")), DmGroupJoin(GroupJoinOutcome.Requested).params)
        listOf(send, DmReaction(ReactionAction.Add), DmGroupCreate, DmGroupJoin(GroupJoinOutcome.Joined))
            .forEach { AnalyticsValidator.requireValid(it) }
    }

    @Test
    fun `live card actions carry only the action and pass GA4 validation`() {
        val watch = LiveCardAction(LiveCardActionType.Watch)
        assertEquals("live_card_action", watch.name)
        assertEquals(mapOf("action_type" to Str("watch")), watch.params)
        assertEquals(listOf("open", "watch", "profile", "report"), LiveCardActionType.entries.map { it.wire })
        LiveCardActionType.entries.forEach { AnalyticsValidator.requireValid(LiveCardAction(it)) }
    }

    @Test
    fun `watch events carry only bucketed params and pass GA4 validation`() {
        assertEquals("watch_app_open", WatchAppOpen.name)
        assertEquals(emptyMap<String, AnalyticsValue>(), WatchAppOpen.params)

        val action = WatchAction(type = WatchActionType.DmReply, outcome = WatchActionOutcome.Expired)
        assertEquals("watch_action", action.name)
        assertEquals(mapOf("action_type" to Str("dm_reply"), "outcome" to Str("expired")), action.params)
        assertEquals(
            listOf("like", "unlike", "repost", "unrepost", "bookmark", "unbookmark", "dm_reply", "dm_react", "create_post", "unknown"),
            WatchActionType.entries.map { it.wire },
        )
        assertEquals(listOf("ok", "account", "unsupported", "expired", "error"), WatchActionOutcome.entries.map { it.wire })

        assertEquals("watch", PostSurface.Watch.wire)
        assertEquals("has_watch", HasWatch(true).name)
        assertEquals("true", HasWatch(true).value)

        listOf(WatchAppOpen, action, InteractPost(PostAction.Bookmark, PostSurface.Watch)).forEach { AnalyticsValidator.requireValid(it) }
        AnalyticsValidator.requireValid(HasWatch(false))
    }

    @Test
    fun `post menu and post text events carry only kinds and pass GA4 validation`() {
        val menu = PostMenuSelect(action = PostMenuAction.ReportPost, surface = PostSurface.PostDetail)
        assertEquals("post_menu_select", menu.name)
        assertEquals(mapOf("action_type" to Str("report_post"), "source_surface" to Str("post_detail")), menu.params)
        val tap = PostTextTap(target = PostTextTarget.Hashtag, surface = PostSurface.Feed)
        assertEquals("post_text_tap", tap.name)
        assertEquals(mapOf("text_target" to Str("hashtag"), "source_surface" to Str("feed")), tap.params)
        AnalyticsValidator.requireValid(menu)
        AnalyticsValidator.requireValid(tap)
    }

    @Test
    fun `link_card_tap carries only the kind of link and passes GA4 validation`() {
        val event = LinkCardTap(action = LinkCardAction.OpenArticle, surface = PostSurface.Feed)
        assertEquals("link_card_tap", event.name)
        assertEquals(mapOf("action_type" to Str("open_article"), "source_surface" to Str("feed")), event.params)
        assertEquals(listOf("open_article", "open_publication", "open_link"), LinkCardAction.entries.map { it.wire })
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `interact_actor carries action and source surface`() {
        val event = InteractActor(action = ActorAction.Follow, surface = PostSurface.Profile)
        assertEquals("interact_actor", event.name)
        assertEquals(
            mapOf(
                "action_type" to Str("follow"),
                "source_surface" to Str("profile"),
            ),
            event.params,
        )
        assertEquals("unfollow", ActorAction.Unfollow.wire)
    }

    @Test
    fun `share carries method content_type and source surface`() {
        val event = Share(method = ShareMethod.ShareSheet, surface = PostSurface.Feed)
        assertEquals("share", event.name)
        assertEquals(
            mapOf(
                "method" to Str("share_sheet"),
                "content_type" to Str("post"),
                "source_surface" to Str("feed"),
            ),
            event.params,
        )
        assertEquals("copy_link", ShareMethod.CopyLink.wire)
    }

    @Test
    fun `interact_feed carries feed_action and source_surface`() {
        val pinFeedView = InteractFeed(action = FeedAction.Pin, surface = PostSurface.FeedView)
        assertEquals("interact_feed", pinFeedView.name)
        assertEquals(
            mapOf(
                "feed_action" to Str("pin"),
                "source_surface" to Str("feed_view"),
            ),
            pinFeedView.params,
        )

        val unpinExplore = InteractFeed(action = FeedAction.Unpin, surface = PostSurface.Explore)
        assertEquals("interact_feed", unpinExplore.name)
        assertEquals(
            mapOf(
                "feed_action" to Str("unpin"),
                "source_surface" to Str("explore"),
            ),
            unpinExplore.params,
        )

        assertEquals("pin", FeedAction.Pin.wire)
        assertEquals("unpin", FeedAction.Unpin.wire)
        assertEquals("feed_view", PostSurface.FeedView.wire)
        assertEquals("explore", PostSurface.Explore.wire)
        AnalyticsValidator.requireValid(pinFeedView)
        AnalyticsValidator.requireValid(unpinExplore)
    }

    @Test
    fun `session_cleared carries bucketed reason and days_since_login`() {
        val event = SessionCleared(reason = SessionClearReason.InvalidGrant, daysSinceLogin = 3)
        assertEquals("session_cleared", event.name)
        assertEquals(
            mapOf(
                // A Str, NOT a LongVal: GA4 custom dimensions are text-only, and a
                // numeric param reports (not set) on every event forever.
                "reason" to Str("invalid_grant"),
                "days_since_login" to Str("2_6"),
            ),
            event.params,
        )
        assertEquals("user_sign_out", SessionClearReason.UserSignOut.wire)
        assertEquals("unknown", SessionClearReason.Unknown.wire)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `days_since_login buckets split around the two-week public-client expiry`() {
        // The boundary that matters: 13 days is still a premature loss, 14 is
        // consistent with natural expiry. Getting this edge wrong would make a
        // spurious-logout regression look like normal token ageing.
        assertEquals("0", bucketDaysSinceLogin(0))
        assertEquals("1", bucketDaysSinceLogin(1))
        assertEquals("2_6", bucketDaysSinceLogin(2))
        assertEquals("2_6", bucketDaysSinceLogin(6))
        assertEquals("7_13", bucketDaysSinceLogin(7))
        assertEquals("7_13", bucketDaysSinceLogin(13))
        assertEquals("14_plus", bucketDaysSinceLogin(14))
        assertEquals("14_plus", bucketDaysSinceLogin(365))
    }

    @Test
    fun `a negative session age clamps to the zero bucket`() {
        // Defence against a device clock moving backwards between login and
        // clear; a raw negative would mint a junk dimension value.
        assertEquals("0", bucketDaysSinceLogin(-1))
    }

    @Test
    fun `session_cleared omits days_since_login when no login timestamp exists`() {
        val event = SessionCleared(reason = SessionClearReason.Unknown, daysSinceLogin = null)
        assertEquals(mapOf("reason" to Str("unknown")), event.params)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `session_read_error carries the bucketed cause class only`() {
        val event = SessionReadError(cause = SessionReadErrorCause.Security)
        assertEquals("session_read_error", event.name)
        assertEquals(mapOf("cause" to Str("security")), event.params)
        assertEquals("io", SessionReadErrorCause.Io.wire)
        assertEquals("serialization", SessionReadErrorCause.Serialization.wire)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `session_read_error_terminal carries the bucketed cause class only`() {
        val event = SessionReadErrorTerminal(cause = SessionReadErrorCause.Security)
        assertEquals("session_read_error_terminal", event.name)
        assertEquals(mapOf("cause" to Str("security")), event.params)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `session_clear_telemetry_lost carries the reason and no session age`() {
        // Recovered at next launch from a durable marker, so the age the clear
        // itself would have reported died with the process that was clearing.
        // Deliberately absent rather than guessed: a bucket invented here would
        // be indistinguishable from one a real clear measured.
        val event = SessionClearTelemetryLost(reason = SessionClearReason.InvalidGrant)
        assertEquals("session_clear_telemetry_lost", event.name)
        assertEquals(mapOf("reason" to Str("invalid_grant")), event.params)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `auth_keyset_regenerated has no params`() {
        assertEquals("auth_keyset_regenerated", AuthKeysetRegenerated.name)
        assertEquals(emptyMap<String, AnalyticsValue>(), AuthKeysetRegenerated.params)
        AnalyticsValidator.requireValid(AuthKeysetRegenerated)
    }

    @Test
    fun `every screen exposes a snake_case route name`() {
        val snakeCase = Regex("^[a-z][a-z0-9_]*$")
        AnalyticsScreen.entries.forEach { screen ->
            assert(snakeCase.matches(screen.screenName)) {
                "${screen.name} has non-snake_case screenName '${screen.screenName}'"
            }
        }
    }

    @Test
    fun `screen names are unique so no two screens merge in GA4`() {
        val names = AnalyticsScreen.entries.map { it.screenName }
        assertEquals(names.size, names.toSet().size, "duplicate screenName in $names")
    }

    @Test
    fun `translate_post carries the language and the model readiness`() {
        val event = TranslatePost("ja", TranslationModelReadiness.NeedsDownload, "es")
        assertEquals("translate_post", event.name)
        assertEquals(
            mapOf(
                "source_language" to Str("ja"),
                "model_state" to Str("needs_download"),
                "target_language" to Str("es"),
            ),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `translate_error carries a bucketed reason, never a message`() {
        val event = TranslateError(TranslationErrorReason.TranslateFailed, "de", "es")
        assertEquals("translate_error", event.name)
        assertEquals(
            mapOf(
                "reason" to Str("translate_failed"),
                "source_language" to Str("de"),
                "target_language" to Str("es"),
            ),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `translation_model_download carries the outcome`() {
        val event = TranslationModelDownload(TranslationDownloadOutcome.DeferredWifi, "ja", "es")
        assertEquals("translation_model_download", event.name)
        assertEquals(
            mapOf(
                "outcome" to Str("deferred_wifi"),
                "source_language" to Str("ja"),
                "target_language" to Str("es"),
            ),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `review_requested carries the moment that triggered it`() {
        val event = ReviewRequested(ReviewTrigger.MediaExit)
        assertEquals("review_requested", event.name)
        assertEquals(mapOf("trigger" to Str("media_exit")), event.params)
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `review_prompt_blocked carries the rule and capped string counts`() {
        val event =
            ReviewPromptBlocked(
                trigger = ReviewTrigger.MediaExit,
                reason = ReviewBlockReason.InsufficientEngagement,
                activeDays = 9,
                likes = 2,
                posts = 3,
            )
        assertEquals("review_prompt_blocked", event.name)
        assertEquals(
            mapOf(
                "trigger" to Str("media_exit"),
                "blocking_reason" to Str("insufficient_engagement"),
                "active_days" to Str("7+"),
                "likes" to Str("2"),
                "posts" to Str("3+"),
            ),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `review block reasons use the agreed wire names`() {
        assertEquals(
            listOf(
                "min_days_since_install",
                "insufficient_engagement",
                "cooldown_90d",
                "max_requests_reached",
                "request_flow_failed",
            ),
            ReviewBlockReason.entries.map { it.wire },
        )
    }

    @Test
    fun `review_flow_error carries the stage, trigger and error label`() {
        val event = ReviewFlowError(ReviewFlowStage.Launch, ReviewTrigger.Post, "internal_error")
        assertEquals("review_flow_error", event.name)
        assertEquals(
            mapOf("stage" to Str("launch"), "trigger" to Str("post"), "error_code" to Str("internal_error")),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `translate_batch sends its count as a STRING bucket`() {
        // Not a LongVal. GA4 custom dimensions are text-only, so a numeric
        // param reports `(not set)` on every event — which is exactly how
        // days_since_login shipped once (nubecita-z2z6) and reported nothing
        // at all. A regression to LongVal here would be invisible in GA4 and
        // green in any test that only checked the value.
        val event = TranslateBatch(4, "ja")
        assertEquals("translate_batch", event.name)
        assertEquals(
            mapOf("translated_count" to Str("3_5"), "source_language" to Str("ja")),
            event.params,
        )
        AnalyticsValidator.requireValid(event)
    }

    @Test
    fun `translated counts bucket at the boundaries`() {
        assertEquals("1", bucketTranslatedCount(1))
        assertEquals("2", bucketTranslatedCount(2))
        assertEquals("3_5", bucketTranslatedCount(3))
        assertEquals("3_5", bucketTranslatedCount(5))
        assertEquals("6_plus", bucketTranslatedCount(6))
        assertEquals("6_plus", bucketTranslatedCount(99))
    }

    @Test
    fun `a zero or negative count cannot mint a junk bucket`() {
        assertEquals("1", bucketTranslatedCount(0))
        assertEquals("1", bucketTranslatedCount(-3))
    }

    @Test
    fun `no two translation events share a wire name`() {
        val names =
            listOf(
                TranslatePost("ja", TranslationModelReadiness.Ready, "es").name,
                TranslateError(TranslationErrorReason.EmptyResult, "ja", "es").name,
                TranslateBatch(1, "ja").name,
                TranslationModelDownload(TranslationDownloadOutcome.Completed, "ja", "es").name,
            )
        assertEquals(names.size, names.toSet().size, "duplicate wire name in $names")
    }

    @Test
    fun `feed_catch_up_exhausted carries the feed type and how many entries the fill wrote`() {
        val event = FeedCatchUpExhausted(FeedType.Following, postsFetched = 249)

        assertEquals("feed_catch_up_exhausted", event.name)
        // A string, not a number: GA4 custom dimensions are text-only, and a
        // numeric param reads as `(not set)` on every event (nubecita-4uw6).
        assertEquals(
            mapOf("feed_type" to Str("following"), "posts_fetched" to Str("249")),
            event.params,
        )
    }

    @Test
    fun `api_error carries the endpoint, the error code and the status as text`() {
        val event = ApiError(endpoint = "app.bsky.feed.getFeed", errorCode = "UpstreamFailure", status = 502)

        assertEquals("api_error", event.name)
        // `status` is a registered GA4 dimension, so it goes out as a string
        // for the same reason `posts_fetched` does.
        assertEquals(
            mapOf(
                "endpoint" to Str("app.bsky.feed.getFeed"),
                "error_code" to Str("UpstreamFailure"),
                "status" to Str("502"),
            ),
            event.params,
        )
    }
}
