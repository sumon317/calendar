# Contributing to calendar

Thanks for wanting to help! calendar is a private, offline-first Android calendar
app written in Kotlin and Jetpack Compose (Material 3) that syncs with the
device's system calendar provider. It has no `INTERNET` permission, and all
contributions must respect that: no analytics, telemetry, ads, or network calls.
The app is licensed under GPL v3 — see [LICENSE](LICENSE).

## Is help needed?

Yes. The most useful contributions right now are:

- **Bug reports with clear reproduction steps** (especially on unusual devices,
  launchers, and Android versions).
- **Focused bug fixes** and regression unit tests.
- **Translations** — all user-facing text lives in
  `app/src/main/res/values/strings.xml`; add a `values-<locale>/strings.xml` and
  list the locale in `app/src/main/res/xml/locales_config.xml`.
- **Accessibility, layout, and icon polish**, including adaptive and themed
  launcher icons.
- **Documentation** (README, this guide, release notes).

Large features are welcome as ideas, but please **open an issue to discuss the
scope before writing a big PR** — this is a part-time maintained project and
not every feature fits its offline, privacy-first design. Small, self-contained
PRs are the easiest to review and merge.

## Where to report what

| Topic | Where |
| --- | --- |
| Bug or crash | [GitHub Issues](../../issues), titled as a bug report |
| Feature request / suggestion | [GitHub Issues](../../issues), titled as an enhancement |
| Documentation or icon problems | [GitHub Issues](../../issues) |
| Security vulnerability | **Privately** via GitHub's "Report a vulnerability" (Security Advisories), not a public issue |

Please do not include personal calendar data, account details, or anything else
sensitive in a public issue or attachment.

## Issue rules

Before opening an issue:

1. **Search existing issues** (open and closed) to avoid duplicates. If you find
   a matching one, add a comment with your details instead of opening a new one.
2. **One issue per report.** Don't bundle several unrelated bugs or ideas.
3. **Be specific and reproducible.** For bugs, include:
   - calendar version (from Settings, or the APK's `versionName`/`versionCode`),
   - Android version, device/model, and launcher if relevant,
   - step-by-step actions, expected result, and actual result,
   - screenshots or a crash log if available (the app's opt-in local crash log
     can be shared from Settings),
   - whether it also happens with only local calendars / after a reinstall.
4. For suggestions, describe the **use case** and what problem it solves, not
   just the requested UI.
5. Be civil and constructive. Maintainers may close issues that lack enough
   information to reproduce, are duplicates, or are outside the project's scope.
6. Never post secrets, signing keys, or private calendar content.

## Building from source

Requirements:

- **JDK 17** (the Gradle build targets JVM 17 bytecode).
- **Android SDK platform 36** — easiest via Android Studio, or set
  `ANDROID_HOME` (or `local.properties` with `sdk.dir=...`) to your SDK path.
- No API keys, services, or network access are needed to build.

From the repository root:

```bash
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. To
install it on a connected device (with USB debugging enabled):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Run the same checks CI runs before opening a PR:

```bash
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

`keystore.properties` and `calc-release.jks` are gitignored. Without them,
release builds fall back to debug signing so local builds never fail; only
maintainers have the signing key used for published releases (see
[RELEASING.md](RELEASING.md)). Never commit signing material.

## Pull requests

1. Fork the repo and create a branch from `main`.
2. Keep the change focused on one issue; reference it in the PR description
   (`Fixes #123`).
3. Run the CI command above and make sure lint and unit tests pass.
4. Follow the existing code conventions:
   - Kotlin + Jetpack Compose / Material 3, matching surrounding files.
   - Put **all user-facing strings in string resources**, never hardcoded in
     composables or XML layouts.
   - Keep logic testable and add unit tests under `app/src/test` for non-trivial
     behaviour.
   - Preserve the no-`INTERNET`-permission, offline-only guarantee.
   - Add an entry under `## [Unreleased]` in [CHANGELOG.md](CHANGELOG.md) for
     user-visible changes.
5. By submitting a contribution, you agree it is licensed under GPL v3 or later,
   matching the rest of the project.

Maintainers may ask for changes or take a while to review — please be patient.
