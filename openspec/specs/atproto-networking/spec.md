# atproto-networking Specification

## Purpose
The shared AT Protocol networking boundary: a single Hilt-provided anonymous `XrpcClient` for public AppView queries over one explicitly-declared, shared Ktor engine, carrying no plugins that mutate request or response bodies, and never constructed inline by feature code.
## Requirements
### Requirement: Anonymous XrpcClient is available for public AppView queries

The app MUST expose a Hilt-provided `io.github.kikin81.atproto.runtime.XrpcClient` singleton whose `baseUrl` is `https://public.api.bsky.app` and whose `authProvider` is the library default (`NoAuth`). Feature code MUST obtain this client via `@Inject` constructor injection — never by constructing `XrpcClient` inline, and never with a different `baseUrl`, unless a future change adds a separately-qualified provider.

#### Scenario: Feature code resolves a handle

- **WHEN** any class declares `@Inject constructor(xrpcClient: XrpcClient, ...)` and calls `IdentityService(xrpcClient).resolveHandle(ResolveHandleRequest(Handle("bsky.app")))` from a coroutine
- **THEN** the call completes successfully and the response's `did` field holds a value starting with `did:plc:`.

#### Scenario: Compile-time graph resolution

- **WHEN** `./gradlew :app:assembleDebug` runs
- **THEN** Hilt's annotation processor validates the `XrpcClient` binding without error and the build produces an APK that can instantiate `XrpcClient` at runtime.

### Requirement: Ktor engine is explicitly declared and shared

The app MUST declare exactly one Ktor client engine — `io.ktor:ktor-client-okhttp` at the version matching the `ktor-client-core` version resolved transitively by the atproto-kotlin runtime — as an `implementation` dependency. The `HttpClient` that backs `XrpcClient` MUST use this engine and MUST be a `@Singleton` in the Hilt graph so both the anonymous client and any future authenticated client share one connection pool.

#### Scenario: OkHttp engine is the sole Ktor engine on the classpath

- **WHEN** `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` runs
- **THEN** the output shows `io.ktor:ktor-client-okhttp` resolved and no other `io.ktor:ktor-client-*` engine artifact is present.

#### Scenario: HttpClient is shared

- **WHEN** Hilt resolves `HttpClient` for two different injection sites in the same `SingletonComponent`
- **THEN** both sites receive the same instance (reference equality) for the lifetime of the process.

### Requirement: Anonymous XrpcClient uses no plugins that mutate request or response bodies

The shared `HttpClient` MUST NOT install Ktor plugins that encode, decode, or otherwise transform request or response bodies (for example, `ContentNegotiation` with a JSON plugin). The library's `XrpcClient` owns JSON serialization internally and installing a body-mutating plugin on the shared `HttpClient` would risk double-encoding or losing error payloads.

#### Scenario: No body-mutating plugin is installed

- **WHEN** the `HttpClient` provider runs
- **THEN** the returned client is constructed via `HttpClient(OkHttp)` with no `install(ContentNegotiation)` or equivalent body-mutating plugin call.

### Requirement: Feature code MUST NOT construct XrpcClient directly

Feature modules, ViewModels, repositories, and data sources MUST obtain `XrpcClient` via Hilt injection. They MUST NOT call the `XrpcClient` constructor, and MUST NOT build their own `HttpClient` for AT Protocol traffic. Construction is the `atproto-networking` capability's responsibility.

#### Scenario: No inline XrpcClient construction in feature code

- **WHEN** `git grep -n 'XrpcClient(' app/src/main` is run
- **THEN** the only match is inside the Hilt-annotated provider function in `AtProtoModule.kt`.

### Requirement: A session-aware client is available for public reads

The app SHALL offer one way to obtain a client for reads that the public AppView serves without a session. It SHALL return the authenticated client when a session exists and the anonymous public-AppView client when none exists, and SHALL wait, without returning either, while the session state is still loading. Obtaining the authenticated client directly SHALL behave as before and SHALL fail when no session exists.

#### Scenario: Signed in

- **WHEN** a read is requested through the session-aware seam and a session exists
- **THEN** the request is sent with the session's credentials to the account's own service

#### Scenario: Signed out

- **WHEN** a read is requested through the session-aware seam and no session exists
- **THEN** the request is sent without credentials to `https://public.api.bsky.app`

#### Scenario: Session still loading

- **WHEN** a read is requested through the session-aware seam before the session state has resolved
- **THEN** no request is sent until the state resolves, and it is then sent as the resolved state requires

#### Scenario: A write with no session

- **WHEN** a write obtains the authenticated client and no session exists
- **THEN** it fails with the no-session error, as it does today

### Requirement: Failures on the public client are reported like authenticated ones

Request failures on the anonymous public-AppView client SHALL be reported through the same failure telemetry as failures on the authenticated client, so that rate limiting or outages affecting guests are visible.

#### Scenario: The public AppView rate-limits a guest

- **WHEN** a guest's request to the public AppView fails with a rate-limit response
- **THEN** an API error is recorded with the endpoint and status, as it would be for a signed-in request
