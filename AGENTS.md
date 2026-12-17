# Repository working notes

## Current priority

Preserve the published Leisure app on A5X (Android 8.1, 2 GB RAM). Study V2 is the active architecture initiative: follow [architecture](docs/STUDY_V2_ARCHITECTURE.md) and [roadmap](docs/STUDY_V2_ROADMAP.md). Consolidate automated qualification; avoid repeated owner-run physical experiments. Do not claim unmeasured performance.

## Rules

- `minSdk` stays 27. Lint `NewApi` is an error.
- `INTERNET` is used only by OPDS catalogs, HTTPS only. Do not add other network use without approval.
- Shared Supernote code goes in `:core`. App screens go in the app module.
- The comic engine mirrors Leisure Vaachak (`vaachak-mobile`). Keep it close to that.
- Keep MIT for independent code. Study-only AGPL reuse is owner-authorized if necessary, but do not import AGPL implementation until the combined Study license, provenance, notices, corresponding-source obligations and Leisure separation are documented and enforced. Never silently mix AGPL into MIT-only distribution.
- Do not add to `config/detekt/baseline.xml`. Fix the finding instead.

## Validation

For Study V2, add host Cargo, JNI, Android, migration, license and security checks as modules become available; do not weaken existing gates. The commands below cover the published Leisure baseline.

```bash
./gradlew detekt
./gradlew :core:testDebugUnitTest :leisure:testDebugUnitTest
./gradlew :core:lintDebug :leisure:lintDebug
./gradlew :leisure:assembleDebug
```
