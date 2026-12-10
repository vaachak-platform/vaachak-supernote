# Quality gates

Every pull request to `main` runs five workflows. All must pass before merge.

| Workflow | File | What it checks |
| --- | --- | --- |
| Android CI | `android.yml` | detekt, unit tests for `:core` and `:leisure`, debug APK build (uploaded as an artifact) |
| Lint & Static Analysis | `lint.yml` | detekt and Android lint. `NewApi` is an error, so nothing newer than API 27 can be called without a check |
| SonarCloud Analysis | `sonar.yml` | Quality gate with unit-test coverage and lint results. Needs the `SONAR_TOKEN` secret |
| CodeQL Security Scan | `codeql.yml` | Java/Kotlin security queries, plus a weekly scheduled run |
| OWASP MobSF Scan | `security-scan.yml` | Android source security scan, uploaded to code scanning |

Dependabot opens weekly update pull requests for Gradle and GitHub Actions. Actions are pinned by commit SHA.

## detekt

`config/detekt/detekt.yml` builds on detekt's defaults. It only relaxes rules where Jetpack Compose conventions need it (function naming, parameter count and layout constants in `@Composable` functions). `config/detekt/baseline.xml` lists findings in code carried over from Leisure Vaachak. New code must not add entries.

## What CI cannot prove

CI runs on the JVM and on x86 Linux. It does not prove behaviour on a Supernote panel, on the A5X's WebView, or with real large comic archives. Record device results in the pull request.
