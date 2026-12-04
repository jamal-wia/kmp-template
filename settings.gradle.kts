// The project name is the app's product name, written only in gradle/libs.versions.toml (app-productName). The
// catalog's accessors do not exist yet in a settings script, so the line is read from the file itself.
rootProject.name = providers
    .fileContents(layout.rootDirectory.file("gradle/libs.versions.toml"))
    .asText
    .get()
    .let { catalog: String -> Regex("""(?m)^app-productName\s*=\s*"([^"]+)"""").find(catalog) }
    ?.groupValues
    ?.get(1)
    ?: throw GradleException("gradle/libs.versions.toml has no app-productName")
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    // The project's own convention plugins (`convention.*`) — see build-logic/README.md.
    includeBuild("build-logic")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

// A git worktree holds tracked files only, and local.properties is gitignored, so a worktree made by hand has none.
// AGP reads sdk.dir from the checkout's own local.properties, then from ANDROID_HOME / ANDROID_SDK_ROOT, then from
// the JVM property android.home. When none of these names an SDK, the main checkout's sdk.dir is handed to AGP as
// android.home. The main checkout is found through git's own layout: the `.git` file of a worktree points into it.
// A plain clone, or a copy without git, is its own main checkout, so nothing changes there.
val mainCheckoutDir: File = run {
    val dotGit = settingsDir.resolve(".git")
    if (!dotGit.isFile) return@run settingsDir
    val pointer: String = dotGit.readLines().firstOrNull { it.startsWith("gitdir:") }?.removePrefix("gitdir:")?.trim()
        ?: throw GradleException("$dotGit is a file but holds no 'gitdir:' line, so the main checkout cannot be found.")
    val gitDir: File = settingsDir.resolve(pointer).normalize()
    val commonPointer: File = gitDir.resolve("commondir")
    when {
        commonPointer.isFile -> gitDir.resolve(commonPointer.readText().trim()).normalize().parentFile
        // Without `commondir` only the worktree layout `<main>/.git/worktrees/<name>` is known to sit inside a main
        // checkout. Anything else (a submodule's `.git/modules/<name>`, say) stays its own main checkout.
        gitDir.parentFile?.name == "worktrees" -> gitDir.parentFile.parentFile.parentFile
        else -> settingsDir
    }
}

// `Properties` keeps trailing whitespace (leading whitespace it strips itself). On Windows
// `echo sdk.dir=C:/... > local.properties` writes one space before the `>`, and AGP then looks for a path ending in a
// space and reports a missing NDK. The check runs only for a value that is going to be used.
// AGP reads local.properties as UTF-8 text (readText), so this reads it the same way. An InputStream would be decoded
// as ISO-8859-1 and mangle a non-ASCII SDK path that the main checkout's build uses correctly.
fun readProperties(file: File): java.util.Properties =
    java.util.Properties().apply { if (file.isFile) load(java.io.StringReader(file.readText())) }

fun readSdkDir(file: File): String? = readProperties(file).getProperty("sdk.dir")

fun requireNoTrailingWhitespace(sdkDir: String, file: File) {
    if (sdkDir.isNotEmpty() && sdkDir.last().isWhitespace()) {
        throw GradleException(
            "sdk.dir in $file ends with whitespace (\"$sdkDir\"), so the Android SDK path it names does not exist. " +
                "Remove the stray space. On Windows a trailing space comes from `echo sdk.dir=C:/... > local.properties`; " +
                "write it as `(echo sdk.dir=C:/...)> local.properties` (parentheses, no space before `>`) " +
                "or edit the file in an editor.",
        )
    }
}

val ownLocalPropertiesFile: File = settingsDir.resolve("local.properties")
val mainLocalPropertiesFile: File = mainCheckoutDir.resolve("local.properties")

// AGP takes an SDK from the checkout's own sdk.dir, then from ANDROID_HOME, ANDROID_SDK_ROOT or android.home. A value
// that names no existing directory is not an SDK for AGP either, so it does not count as named here.
val environmentNamesSdk: Boolean =
    listOf(System.getenv("ANDROID_HOME"), System.getenv("ANDROID_SDK_ROOT"), System.getProperty("android.home"))
        .any { !it.isNullOrEmpty() && java.io.File(it).isDirectory }

// AGP reads the checkout's own sdk.dir first. A stray space makes AGP reject that value and fall through to the next
// source. When the environment names a real SDK, the stray space is AGP's own warning and not this build's failure;
// without such an SDK the build would fail, so the value is refused here with the reason.
val ownSdkDir: String? = readSdkDir(ownLocalPropertiesFile)
if (ownSdkDir != null && !environmentNamesSdk) requireNoTrailingWhitespace(ownSdkDir, ownLocalPropertiesFile)

// A worktree has no local.properties of its own. When no SDK is named anywhere, the main checkout's sdk.dir is handed
// to AGP through android.home; a choice the developer made (a real SDK in the environment) is never overridden.
// android.home is a JVM system property, set here while this build is configured. Whether a later build in the same
// Gradle daemon still sees it has not been verified; it is only set when no SDK is named, so a developer's SDK is
// never affected.
// The own sdk.dir counts as naming an SDK only when it names an existing directory, as an environment value does.
val ownSdkNamesDir: Boolean = !ownSdkDir.isNullOrEmpty() && settingsDir.resolve(ownSdkDir).isDirectory
if (!ownSdkNamesDir && !environmentNamesSdk) {
    readSdkDir(mainLocalPropertiesFile)?.takeIf { it.isNotEmpty() }?.let { sdkDir ->
        // Checked only now, for the value that is about to be used.
        requireNoTrailingWhitespace(sdkDir, mainLocalPropertiesFile)
        // A relative value is relative to the main checkout, where the file names it, not to this worktree.
        System.setProperty("android.home", mainCheckoutDir.resolve(sdkDir).path)
    }
}

// local.properties is gitignored (credentials, the SDK path), so a git worktree has none unless it
// was linked by hand, and one made by an IDE or by hand often holds only `sdk.dir`. Builds read this merge: the main
// checkout's file as the base and the checkout's own file on top, key by key. Without it a worktree build would
// silently run with empty credentials. Read once here; build scripts take it from
// `gradle.extra["localProperties"]` and never print a value. In a plain clone both files are the same file.
val mergedLocalProperties = java.util.Properties().apply {
    putAll(readProperties(mainLocalPropertiesFile))
    putAll(readProperties(ownLocalPropertiesFile))
}
gradle.extra["localProperties"] = mergedLocalProperties
// Where gitignored files that a worktree lacks (a keystore, say) are looked up second.
gradle.extra["mainCheckoutDir"] = mainCheckoutDir

include(":app")
include(":baselineprofile") // feature:baseline-profile:line
include(":build-checks") // feature:build-checks:line
include(":detekt-rules") // feature:custom-detekt-rules:line
include(":tools:screenshot") // feature:screenshots:line

include(":core:analytics")
include(":core:coroutines")
include(":core:database")
include(":core:designsystem")
include(":core:logger")
include(":core:network")
include(":core:outbox")
include(":core:platform")
include(":core:push")
include(":core:session")
include(":core:settings")
include(":core:test-utils")
include(":core:testing")
include(":core:util")

include(":feature:sample") // feature:sample-feature:line
include(":feature:settings") // feature:settings-feature:line
