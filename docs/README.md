# Documentation

One file per group of mechanisms. Every mechanism has a section of its own: what it is, how it works, how to use it,
its limits.

<!-- feature:template-only:begin -->
- [Creating a project from the template](creating-a-project.md) — the init script, choosing features, how a feature is
  cut out, adding a mechanism to the template.
<!-- feature:template-only:end -->
- [Build and machine](build-and-machine.md) — Gradle, toolchains, the build queue, what a developer's machine needs.
- [Code quality](code-quality.md) — detekt, the project's own rules, source guards.
- [Testing](testing.md) — the test kit, Robolectric, hang and leak guards, UI tests.
- [App frame](app-frame.md) — start-up, navigation, dependency injection, settings, dev tools.
- [UI kit](ui-kit.md) — the design system and its components.
- [Network, session, data](network-session-data.md) — HTTP client, session, storage, outbox.
- [Builds and release](builds-and-release.md) — build types, signing, build scripts, artifacts.
- [iOS shell](ios-shell.md) — the Xcode project, configuration files, schemes.

The main [README](../README.md) has the short list of everything and the architecture overview.
