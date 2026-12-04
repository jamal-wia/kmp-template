plugins {
    id("convention.kmp.library")
    id("convention.robolectric")
    alias(libs.plugins.kotlinSerialization)
}

// Test kit shared by every module's tests. Consumed from `commonTest` only — never from a production
// source set: kotlinx-coroutines-test and Ktor's MockEngine must not reach the app. See README.md here, and
// README_FLAKY_TESTS.md for the classes of flaky test the kit exists to prevent.
//
// Nothing in the kit may name a type of `:core:network` or of a feature: those modules' own tests are
// consumers of it, so depending on them would be a project cycle. FakeHttp therefore repeats the app's JSON settings.
//
// Consumers: `testImplementation` reaches only `src/test`. A `commonTest` or `androidUnitTest` consumer needs this
// module in its own source set's dependency block.
kotlin {
    // These utilities live in `commonMain` and `androidMain` — compilations whose names do NOT contain "Test",
    // so a global opt-in registered against test compilations does not reach here. Without this block every file
    // naming `TestCoroutineScheduler`, `UnconfinedTestDispatcher` or `runTest` would need its own file-level `@OptIn`.
    targets.configureEach {
        compilations.configureEach {
            compileTaskProvider.configure {
                compilerOptions.optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            // `api`, not `implementation`, for what appears in a signature of the kit: a consumer that builds a
            // `mockClient` names Ktor's `HttpClient`, `MockEngine` and `Json`, and all of it has to be on its own
            // compile path.
            // A consumer that records a flow names `CoroutineScope`. // feature:flow-recording:line
            // One that asserts a `Dp` names it. // feature:assertion-kit:line
            api(projects.core.coroutines)
            api(libs.kotlinx.coroutines.test)
            api(libs.kotlin.test)
            api(libs.kotlinx.serialization.json)
            api(libs.ktor.client.mock)
            api(libs.ktor.client.content.negotiation)
            api(libs.ktor.serialization.kotlinx.json)
            // feature:state-keeper-reload:begin
            // StateKeeperDispatcher.reload(): the module names the type directly, and a direct use declared
            // indirectly is how a working build breaks on someone else's dependency change.
            api(libs.essenty.state.keeper)
            // feature:state-keeper-reload:end
            // feature:assertion-kit:begin
            // Dp, for the tolerance assertions.
            api(libs.compose.ui)
            // feature:assertion-kit:end
        }

        androidMain.dependencies {
            // MainDispatcherRule: the handler dispatcher of the main looper. The artifact is already in every
            // app's graph (Compose brings it); naming it here makes the direct use explicit.
            api(libs.kotlinx.coroutines.android)
            // The source-guard helpers read the real tree, and MainDispatcherRule is a JUnit 4 rule.
            api(libs.junit)
            // MainDispatcherRule idles the main looper before it inspects (ShadowLooper). Robolectric itself
            // comes from the consumer's test classpath, so it is not exposed from here.
            compileOnly(libs.robolectric)
        }
    }
}

android {
    namespace = "com.example.template.core.testutils"
}
