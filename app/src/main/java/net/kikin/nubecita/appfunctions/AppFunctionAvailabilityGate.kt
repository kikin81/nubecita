package net.kikin.nubecita.appfunctions

import android.content.Context
import android.os.Build
import androidx.appfunctions.AppFunctionManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.kikin.nubecita.bootstrap.AppInitializer
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.common.coroutines.ApplicationScope
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Hides Nubecita's functions from agents while nobody is signed in, and shows
 * them again on sign-in. The functions also check the session themselves, so
 * this only keeps agents from offering something that can't work.
 *
 * It runs when the app process starts, so between an install and the first
 * launch the functions are listed (their manifest default) and answer with a
 * signed-out error.
 */
@Singleton
internal class AppFunctionAvailabilityGate
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val sessionStateProvider: SessionStateProvider,
        @param:ApplicationScope private val scope: CoroutineScope,
    ) {
        fun start() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
            scope.launch {
                sessionStateProvider.state
                    .filter { it !is SessionState.Loading }
                    .map { it is SessionState.SignedIn }
                    .distinctUntilChanged()
                    .collect { signedIn -> setEnabled(signedIn) }
            }
        }

        private suspend fun setEnabled(enabled: Boolean) {
            // Nothing here may throw: the application scope has no exception
            // handler, so an escape would crash the app on every start.
            val manager =
                try {
                    AppFunctionManager.getInstance(context)
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    Timber.w(e, "AppFunctionManager unavailable")
                    null
                } ?: return
            val state =
                if (enabled) {
                    AppFunctionManager.APP_FUNCTION_STATE_ENABLED
                } else {
                    AppFunctionManager.APP_FUNCTION_STATE_DISABLED
                }
            FUNCTION_IDS.forEach { id ->
                try {
                    manager.setAppFunctionEnabled(id, state)
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    // The system may still be indexing the functions right after an install.
                    Timber.w(e, "Couldn't set AppFunction %s enabled=%s", id, enabled)
                }
            }
        }

        internal companion object {
            // The ids KSP generates on NubecitaAppFunctionService. Spelled out
            // because that class is API 36+ and lint rejects reading even its
            // constants from here; AppFunctionIdsTest keeps the two in step.
            private const val SERVICE = "net.kikin.nubecita.appfunctions.BaseNubecitaAppFunctionService"
            val FUNCTION_IDS =
                listOf(
                    "$SERVICE#prepareBlueskyPost",
                    "$SERVICE#bookmarkPost",
                    "$SERVICE#unbookmarkPost",
                    "$SERVICE#listBookmarkedPosts",
                    "$SERVICE#saveDraft",
                    "$SERVICE#listDrafts",
                )
        }
    }

@Module
@InstallIn(SingletonComponent::class)
internal object AppFunctionsModule {
    @Provides
    @IntoSet
    fun availabilityGate(gate: AppFunctionAvailabilityGate): AppInitializer = AppInitializer { gate.start() }
}
