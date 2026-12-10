# Contributing to Vaachak for Supernote

Thank you for helping. This app runs on Supernote e-ink tablets, including the A5X and A6X on Android 8.1 with 2 GB of RAM, so changes are judged by how they behave on the device first.

## Branches and pull requests

- Work on a feature branch and open a pull request against `main`. One coherent change per pull request.
- `main` is protected: squash merge, no force pushes, required checks must pass and review comments must be resolved.
- Fill in the [pull request template](.github/pull_request_template.md): scope, commands you ran, the devices you tested on, and screenshots for any screen you changed.
- Do not weaken a quality gate, skip a test, raise `minSdk`, or add to the detekt baseline without explaining why in the pull request.

## Coding standards

- Kotlin, Jetpack Compose and Material 3. Dependency versions live only in `gradle/libs.versions.toml`.
- `minSdk` is 27. Lint treats `NewApi` as an error. Guard anything newer with `Build.VERSION.SDK_INT`.
- detekt must pass with no new baseline entries. The baseline only holds findings in code carried over from Leisure Vaachak.
- E-ink first: black on white, no animations or translucent overlays, generous touch targets. Page turns use the shared refresh policy in `:core`.
- Shared Supernote behaviour (device detection, refresh, theme, settings) goes in `:core`. App-specific screens go in the app module.
- Treat every file as untrusted. Bound reads, validate archives, and show a plain-language error instead of crashing.
- Keep pure logic testable on the JVM, and add unit tests for it in the same pull request.
- The comic engine in `leisure/.../ui/comics` is kept close to Leisure Vaachak's so fixes can move both ways. Note any intentional divergence in the pull request.
- Do not copy code from AGPL projects such as inkread into this MIT repository. Reading them for ideas is fine.

## Before you push

```bash
./gradlew detekt
./gradlew :core:testDebugUnitTest :leisure:testDebugUnitTest
./gradlew :core:lintDebug :leisure:lintDebug
./gradlew :leisure:assembleDebug
```

See [quality gates](docs/QUALITY_GATES.md) for what CI checks.

## Commits and files

- Use clear, semantic commit messages and file names.
- Never commit secrets, signing keys, private or copyrighted books and comics, or build output.
- Report security issues privately as described in [SECURITY.md](SECURITY.md).
