## Summary
<!-- What changes and why. Link the issue if there is one. -->

## Scope and non-goals

## Devices and testing
- [ ] Supernote A5X or A6X (Android 8.1) tested on device, screenshots attached for changed screens
- [ ] Newer Supernote (Nomad / Manta) checked, or N/A
- Commands run:
  ```
  ./gradlew detekt
  ./gradlew :core:testDebugUnitTest :leisure:testDebugUnitTest
  ./gradlew :core:lintDebug :leisure:lintDebug
  ./gradlew :leisure:assembleDebug
  ```

## E-ink and UI
- [ ] Black on white, no animations, no translucent overlays
- [ ] User-facing text and error messages are plain language

## Security and storage
- [ ] No secrets, signing keys, private books or comics committed
- [ ] File and archive input is bounded and validated; errors are shown, not crashed on
- [ ] No new permission or network use (INTERNET is only for HTTPS OPDS catalogs), or the reason is explained
- [ ] Storage or settings format changes include a migration note, or N/A

## Quality gates
- [ ] Android CI, Lint, SonarCloud, CodeQL and MobSF pass
- [ ] No quality gate weakened, no test skipped, nothing new added to the detekt baseline
- [ ] Documentation updated
