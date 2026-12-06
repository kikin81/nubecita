package net.kikin.nubecita.core.profile.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import net.kikin.nubecita.core.profile.ActorProfileRepository
import net.kikin.nubecita.core.profile.BenchActorProfileRepository
import javax.inject.Singleton

// Bench-flavor parallel of the production module, same FQN, binding the
// offline BenchActorProfileRepository.
//
// NOT `internal`: downstream instrumentation tests reach this class
// via `@TestInstallIn(replaces = [ActorProfileModule::class])`, which
// requires the module type to be addressable from outside `:core:profile`.
// The `@Binds` method itself stays `internal` because Hilt's generated
// factory lives in the same module — no caller needs the bind function
// directly. Mirrors `core/auth/.../AuthBindingsModule` and
// `core/preferences/.../UserPreferencesBindingsModule`.
@Module
@InstallIn(SingletonComponent::class)
abstract class ActorProfileModule {
    @Binds
    @Singleton
    internal abstract fun bindActorProfileRepository(impl: BenchActorProfileRepository): ActorProfileRepository
}
