# detekt-rules

The project's own [detekt](https://detekt.dev) rules (rule set id `project`). Build tooling, not app
code: nothing here ships in the APK or the iOS framework. detekt loads the jar into its own
classloader when a detekt task runs.

Wired in three places: `include(":detekt-rules")` in `settings.gradle.kts`,
`detektPlugins(project(":detekt-rules"))` in the root `build.gradle.kts`, and the `project:` section
of `detekt.yml` / `detekt-tests.yml`. Discovery goes through the ServiceLoader entry in
`src/main/resources/META-INF/services/`.

| Rule | What it enforces |
|---|---|
| `ExplicitTypeAnnotation` | An explicit type wherever the declaration does not name it (`val repo = create()` is reported, `val count = 0` and `val m = Matcher(cfg)` are not). Delegates included: `val x: Repo by inject()`. | <!-- feature:rule-explicit-types:line -->
| `KoinSingleRequiresReason` | `factory` by default. A `single` needs, as the first line of the comment above it, `// single: <STATE\|RESOURCE\|STARTUP\|EXPENSIVE\|LIBRARY> — <reason>`; `STATE` names the member in backticks. | <!-- feature:rule-koin-single-reason:line -->
| `KoinSingleTagOnFactory` | No `single:` tag above a `factory` — it is the trace of a stateful single turned into a factory. | <!-- feature:rule-koin-single-reason:line -->
| `KoinBindInsteadOfTypeArgument` | `single { Impl() } bind Api::class`, not `single<Api> { Impl() }`. | <!-- feature:rule-koin-bind-over-type-argument:line -->
| `KoinInlineGetArgument` | Dependencies resolve into typed locals at the top of a definition (`val dao: Dao = get()`), never inline. | <!-- feature:rule-koin-no-inline-get:line -->
| `KoinFunctionArgumentToConstructor` | A class takes the objects it calls, not lambdas; library types that require a function go to `allowedConstructors`. | <!-- feature:rule-koin-no-function-arguments:line -->
| `PropertyUsedBeforeDeclaration` | A property used from an `init` block (or an earlier initializer) before its own declaration has run. | <!-- feature:rule-property-before-declaration:line -->
| `NativeIllegalTestName` | A backtick test name with `,()[]{}<>` — Kotlin/Native rejects it, only the iOS test compile shows it. Runs in `detektTestNames`. | <!-- feature:native-test-names:line -->

Every rule is purely syntactic: detekt runs here without a compile classpath. Each rule's KDoc has the
reported / not reported examples; the tests in `src/test` are the specification.

```bash
./gradlew :detekt-rules:test
```
