package net.kikin.nubecita.core.drafts.di

import android.content.Context
import android.os.Build
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineDispatcher
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.common.session.SessionClearable
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.internal.DefaultDraftDeviceIdentity
import net.kikin.nubecita.core.drafts.internal.DefaultDraftImageStore
import net.kikin.nubecita.core.drafts.internal.DefaultDraftRepository
import net.kikin.nubecita.core.drafts.internal.DraftDeviceIdentity
import net.kikin.nubecita.core.drafts.internal.DraftImageStore
import net.kikin.nubecita.core.drafts.internal.DraftMediaSessionClearable
import javax.inject.Singleton

/** Bindings shared by both flavors. Only the wire layer (`DraftRemoteModule`) differs. */
@Module
@InstallIn(SingletonComponent::class)
abstract class DraftsModule {
    @Binds
    @Singleton
    internal abstract fun bindDraftRepository(impl: DefaultDraftRepository): DraftRepository

    @Binds
    @Singleton
    internal abstract fun bindDraftImageStore(impl: DefaultDraftImageStore): DraftImageStore

    // Joins the set DefaultAuthRepository.signOut() runs before the session is
    // revoked: removes the account's draft images from this device.
    @Binds
    @IntoSet
    internal abstract fun bindDraftMediaSessionClearable(impl: DraftMediaSessionClearable): SessionClearable

    companion object {
        @Provides
        @Singleton
        internal fun provideDraftDeviceIdentity(
            @ApplicationContext context: Context,
            @IoDispatcher dispatcher: CoroutineDispatcher,
        ): DraftDeviceIdentity =
            DefaultDraftDeviceIdentity(
                // Never backed up or transferred, so a restored install gets its
                // own id instead of claiming another device's images.
                dir = context.noBackupFilesDir,
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                dispatcher = dispatcher,
            )
    }
}
