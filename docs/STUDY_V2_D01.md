# SN-V2-D01 — Native Rust foundation

**Status:** source candidate / not release-ready. Baseline `d35227a6ebf77cee73aec2d16e617c50bd72027a` (D00, PR #35). Owner confirmed archive and cleanup. This is a partial implementation of the architecture, not a finished reader, handwriting engine or APK.

## Implemented boundaries

- `native/`: Android-independent Cargo workspace, pinned Rust 1.90.0, lockfile, no external Cargo crates. `vaachak-engine` contains cache, reader scheduling, editable ink, a vendor-neutral refresh policy and the PDF/EPUB `PageSource` seam. `vaachak-ffi` is a bounded C ABI with panic containment; a small C JNI shim marshals committed stroke batches. No raw native handles cross JNI.
- `:study-native`: opt-in Android library (`-PstudyV2=true`), Kotlin device inventory and lifecycle controller, Java native entry points callable from Kotlin, API 27, arm64-v8a, NDK 27.2.12479018. No manifest permissions, exported components, app identity or release signing. No change to `:core`, `:leisure`, published releases or existing workflows. The Study library is not yet in the existing default Sonar/CodeQL/MobSF application analysis; integrate it and native security/coverage before D04, without weakening existing gates.
- `tools/study-native-host.sh`: locked, offline Cargo unit tests/Clippy and Linux JVM/C/Rust contract smoke using `-Xcheck:jni`.
- `tools/study-native-build.sh`: pinned NDK API 27 target, ABI/symbol checks, AAR packaging through Gradle. `tools/verify-study-aar.py` verifies ABI, ELF type, manifest and JNI class. `Study V2 Native Foundation` CI runs these checks plus Android Detekt/lint/unit tests; no emulator or device required. This is build evidence, not a runtime or performance test.

## Memory, scheduling and contracts

Maximum raster side 4096 pixels, RGBA raster ≤16 MiB, retained page cache ≤48 MiB and ≤8 entries. A5X 1404×1872 RGBA page = 10,513,152 bytes (10.03 MiB). Budget covers owned retained raster bytes only, not parser/decoder memory, the in-flight raster or Android display copies; total application memory must be bounded when actual backends are added. Cache keys use an edition SHA-256 byte array, layout fingerprint and page index; the actual document hashing and anchor mapping are D02 responsibilities.

Current/next/previous priority; at most one in-flight ticket; stale completions rejected after select/close; cancellation acknowledged only after worker exit. Prefetch protects the visible page and higher-priority next page, evicts only unprotected LRU entries and attempts each candidate once per selection. No thread/executor or actual rendering backend is supplied yet. No cached publication handles are retained in D01.

Committed ink: x/y in [0,1,000,000], pressure in [0,1024], ≤6,000 points / ≤256 strokes per page, bounded redo history through move semantics. Validate batch before changing model; commit, undo, redo are host primitives. JNI transfers an entire bounded stroke (≤18,000 integers), not per-point work; contract version 1, raster byte count and validation only are exposed. No persistence, eraser, coordinate transforms or committed overlay drawing yet. D02 must implement these and durable data migration.

Refresh policy defers manual/full-cadence intent until writing ends. No hardware refresh is issued in D01. Integrating the policy with an actual window/pen lifecycle and overlay reconciliation is required before claiming AR10 on-device.

## Firmware and InkRead provenance

Reference reviewed: [InkRead v1.4.1](https://github.com/j-raghavan/inkread/tree/6711c70004c0485d25e3df9838f625c5c447490f), exact commit `6711c70004c0485d25e3df9838f625c5c447490f` (2026-11-27). The reference is not a claim that the user's tested APK was independently identified by hash. Source reviewed: `app/src/main/java/dev/jraghavan/inkread/eink/SupernoteInk.kt`, `SupernoteEinkAdapter.kt`, `docs/EINK-LIMITS.md`, `Cargo.toml`, `app/build.gradle.kts`.

The upstream implementation uses a firmware-owned live overlay, an app-side ink representation, page read-ahead, PDFium and native EPUB processing. Its ink client names `service_myservice` / `service.myservice`; its comments qualify reachability on a Nomad and identify older-vs-newer device limitations. B0 A5X evidence confirmed RK3326/API 27 and customized view root / `opt_service`, not the accessibility or protocol of that ink endpoint. A filtered service list cannot establish endpoint absence. The owner's actual InkRead experience confirms feasibility on their device, not that Vaachak can already access the same interface.

D01 code is independently authored. Only architecture and candidate service names (interoperability facts) are adopted; no InkRead implementation, transaction codes, upstream binaries or dependency source is copied. Optional inventory probes presence through service lookup only, not permission or correctness. `OverlayController` has no real vendor transport: default must be unavailable; injected mock transport tests lifecycle, claim failure, release/clear attempt and terminal blocking. No undocumented hardware commands, root, privilege escalation, firmware edits or global gesture manipulation. Direct reuse remains authorized if justified, subject to ADR-002 BEFORE source incorporation. Real firmware claim/coordinate alignment/reconciliation, dual erasers and safe window lifecycle remain a release blocker.

## Dependencies and licensing

Local crates: MIT, existing root LICENSE retained. No external Cargo packages; Rust standard library/toolchain and Android NDK runtime are separate provenance/notice obligations for distribution. Do not ship a public release until required runtime notices are included. Candidate PDFium/pdfium-render, EPUB parser, shaping/rasterization libraries are not selected or pinned by D01; D02 must audit exact versions, native API/ABI, licenses, binary provenance, font licenses, resource limits, malformed inputs and document fidelity before integration. Do not import AGPL code into MIT-only distribution. The AAR is a development artifact, not a released Study APK.

## AR01–AR15 status

| Requirement | D01 state |
|---|---|
| AR01, AR02 | Host-independent Rust source / CI pending |
| AR03 | PageSource seam only; PDFium and EPUB parser/layout not implemented |
| AR04, AR05 | Bounded owned raster cache and single-worker scheduling primitives; real worker/session implementation pending |
| AR06 | A5X ink endpoint capability and operation unverified; no real transport |
| AR07 | Committed stroke model and separate overlay lifecycle boundary; no actual overlay |
| AR08 | Edition/layout/page cache key only; reflow anchors pending |
| AR09 | Bounded JNI validation contract, host and cross-build qualification pending |
| AR10 | Host refresh intent policy; no on-device claim |
| AR11, AR12, AR14 | Study Core, storage, identity integration and migration pending |
| AR13 | No network permissions or dependencies in this library |
| AR15 | Isolated opt-in module; original workflows unchanged; regression CI pending |

## Qualification record

Candidate checks performed in preparation environment: C JNI syntax with actual JDK 21 headers; Java compilation; 13 JVM JNI assertions against a **mock C backend**, not the Rust implementation; six exact Kotlin overlay tests using host Kotlin compiler and assertion shim, not Gradle/JUnit; TOML/YAML/Python/shell syntax checks; installer conflict/rollback simulation. No installed Rust compiler, Android SDK/NDK or physical Supernote runtime in this environment. Cargo tests, Clippy, actual JNI-to-Rust smoke, Android packaging/lint/Detekt, API 27 runtime and physical performance remain pending. CI must be green before considering D01 source integration accepted; runtime/hardware and actual reader backend work remain explicitly open. No new manual device acceptance round. The later consolidated qualification must record unmeasured performance honestly.
