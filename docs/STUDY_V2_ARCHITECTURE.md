# Study for Supernote — V2 architecture decision

Status: **D01–D03 integration candidates CI-qualified; D04 consolidated candidate, CI pending** (2026-12-17).
Repository: `vaachak-platform/vaachak-supernote` (no new repository).
Scope: Study only. The published Leisure app and its shared dependencies remain compatible and unchanged unless separately reviewed.

## Context and evidence

The experimental Android Study port (SN-S01 through SN-S02-A7-R3.1, followed by B0 QA diagnostics) is a legacy reference, not a released Study version for Supernote. The Android Study v1.0.0 in `vaachak-study` is a separate published application. Preserve the local port, data and evidence before starting the rewrite.

Target: A5X, RK3326, arm64-v8a, Android 8.1/API 27, 1404 × 1872, approximately 2 GiB RAM, Chauvet 2.29.43. A6-R1.1 was physically accepted with remaining pen lag; A7-R2 passed 7/7 device tests; R3.1 opened both supplied real-world EPUBs, but subsequent integrated tests passed only 5/7 (notebook persistence navigation timeouts) and the owner reported slower EPUB-linked handwriting. Pagination is a suspected explanation for the timeouts, not a confirmed cause.

B0 measured native View vector, incremental bitmap and buffered SurfaceView, with no Compose, WebView or database. Physical ratings were noticeable lag on empty vector/bitmap pages and unusable on dense pages and both SurfaceView cases. Six nonempty runs reported processing p95 of 1–5 ms and drawing/submission p95 of 104–250 ms. Combined Android graphics statistics showed 238/239 janky frames, p95 150 ms. These are software timings and unequal workloads, not panel latency. Owner comparison on the same A5X: native Notes, native PDF annotation, InkRead PDF and EPUB annotation all showed immediate ink; Vaachak showed noticeable lag. InkRead also provided seamless page and book navigation. No further manual feasibility rounds are requested. Exact InkRead release/build used for that comparison was not independently pinned.

## ADR-001: Vaachak-owned architecture, selective reuse

Build in this repository on a dedicated Study rearchitecture branch from the documented main baseline. Keep Kotlin for the Android shell and learning logic; use a host-testable Rust engine for document processing, pagination, caching and ink geometry. Learn from InkRead's architectural separation and use permissively licensed libraries. Selective direct reuse of proven InkRead code is authorized when justified by performance or compatibility; do not assume a fork is mandatory. No copied/adapted AGPL code enters an MIT-only combined application without the license transition described below. Do not substitute a rewrite in Rust for a working firmware live-ink path.

```
Kotlin lightweight E Ink UI: Home / Library / Reader / Notes / Practice / Tutor / Settings
  | workspace controller (stable document session, navigation, reading anchors)
  +-- Study Core (local learning data, scheduling, exams, curriculum)
  +-- JNI boundary (coarse operations, bounded buffers, explicit ownership)
        | Rust reader orchestration
        +-- PDFium PDF adapter
        +-- EPUB parser / native layout / pagination
        +-- bounded cache / prefetch
        +-- editable ink model / geometry / annotations
        +-- device-independent refresh policy
  +-- Supernote device adapter (Android / firmware capabilities)
        +-- live ink overlay, stylus, coordinate transforms, refresh
  | local SQLite / Room (durable Study data; one canonical identity model)
```

Live ink: digitizer → firmware-managed visual path → panel; independently collect editable stroke data → commit model → durable store. No database, EPUB parsing, general UI state, or JNI per-point synchronous work on the immediate visual path. Reconcile wet ink and committed ink without flicker, missing or duplicate strokes; disable/clear overlay on cancellation, focus loss, background, navigation or failure. Hardware interface and application-level permission on RK3326 must be verified; no guessed Binder transaction codes, root, firmware modification or privilege escalation. Conventional fallback must not be described as native-speed; if acceleration cannot be qualified, release is blocked or explicitly labeled unqualified.

## Requirements (AR01–AR15)

| ID | Requirement |
|---|---|
| AR01 | Rust workspace builds/tests on host independent of Android. |
| AR02 | No Android types in Rust domain model; platform adapter separate. |
| AR03 | Native PDF/EPUB reading pipeline without WebView; qualify content fidelity, accessibility and complex scripts. |
| AR04 | Explicit memory budgets, bounded document sessions, page caches and eviction. |
| AR05 | Async cancellable next-page preparation; never block pen path. |
| AR06 | Firmware-assisted live handwriting on A5X; verify capability and permissions. |
| AR07 | Separate immediate visual and editable committed ink paths. |
| AR08 | Reflow-aware anchors; preserve edition, PDF page coordinates and EPUB text/resource anchors across layout changes. |
| AR09 | Coarse JNI boundaries; minimize copies, enforce safe lifetimes and validate inputs. |
| AR10 | E Ink refresh policy with no app-requested full flashes while writing. |
| AR11 | Unified document, annotation, notebook and learning record identity; avoid duplicate records. |
| AR12 | Learning, parsing and storage work cannot contend with live ink. |
| AR13 | Offline Study: no AI, accounts, cloud, telemetry or unnecessary network permissions. |
| AR14 | Migration preserves legacy data, source associations and original documents; transaction, rollback and fixture verification. |
| AR15 | Leisure, other Vaachak repositories, existing releases and quality gates unaffected. |

## Proposed components (not yet selected/pinned)

`native/` Cargo workspace: reader, PDF, EPUB, layout, ink, cache, E Ink policy, JNI; consolidate where appropriate. Candidate dependencies: PDFium, pdfium-render, rbook, tiny-skia, ab_glyph, JNI bindings. Verify versions, transitive licensing, Android API 27/ABI compatibility, native binary provenance and build reproducibility before adoption. Font shaping, Unicode, tables, images, CSS, reflow and malformed publication limits need explicit regression coverage. Rust is not a guarantee of display speed. Preserve offline resource admission and bounded memory, archive/XML/image defenses, isolation and safe handling of untrusted documents; do not weaken quality/security policies to gain speed.

Kotlin `:study` / `:study-core` may reuse suitable existing data and learning functionality; `:core` / `:leisure` remain stable. The app owns local canonical IDs and revisions. Direct on-page PDF and EPUB annotation, standalone notebooks, linked text/ink notes, both erasers, undo/redo, notes filtering/editing and reading-position return are required. EPUB annotation reflow must be deterministic or visibly flagged rather than silently misplaced. Existing MIT code can remain MIT with notices. App identity and signing compatibility must be verified before an in-place upgrade; do not uninstall or clear device data. PIN/privacy encryption, AI, cloud, native .note format modification and emulator testing are deferred/excluded as previously agreed.

## Licensing and source provenance (ADR-002)

Owner approved changing the Supernote Study license if necessary, not a blanket relicensing of unrelated projects. Default: MIT for independently implemented Vaachak code and compatible dependencies. Architectural ideas and public interoperability facts are distinct from copying implementation. If incorporating InkRead AGPL-3.0-only implementation, document exact upstream commit, files, modifications, dependency notices and corresponding source/build instructions; the combined Study application must comply with AGPL-3.0, including applicable source obligations. Before that code is introduced, update the Study-specific license, README, distribution notices and CI license checks; assess shared-module boundaries and whether Leisure can remain separate. No repository-wide license change at this documentation checkpoint. Do not imply MIT applies to a combined AGPL derivative merely because it is a separate module. Maintain provenance for independent implementations and upstream reuse; consult licensing counsel for uncertain combinations.

Reference (technical investigation, not a dependency pin): [InkRead](https://github.com/j-raghavan/inkread), [AGPL v3](https://www.gnu.org/licenses/agpl-3.0.html), [Supernote developer documentation](https://docs.supernote.com/en). Exact accessible A5X firmware interface remains an implementation dependency; native plugin integration is a secondary option, not a required architecture.

## Performance gates and qualification

Targets (not achieved measurements): physical nib-to-ink median ≤30 ms, p95 ≤50 ms, median within 15 ms of native Notes; pen processing p95 ≤5 ms; input-to-draw p95 ≤25 ms; eraser p95 ≤50 ms; warm navigation ≤300 ms; reader-to-writing and return ≤500 ms; cached page preparation ≤200 ms; zero missing committed strokes, app-requested full flashes while writing, crashes/ANRs. Compare book open/switch and page turns with InkRead; measure cold/warm separately. Physical panel latency is not screenshot timing. A5X constraints and any target exception must be explicit and owner-approved.

Automate Cargo tests, Kotlin tests, JNI integration, Android builds, lint/Detekt/Sonar, CodeQL/security/dependency/license checks, migration and hostile input tests, synthetic and legally distributable EPUB/PDF corpus, visual assertions across all screens, and performance regression where possible. Cover standalone/PDF-linked/EPUB-linked dense writing, PDF/EPUB direct annotations, erasers, reflow, long sessions, note identity and persistence. No repeated owner-run exploratory tests or intermediate manual forms. At most one consolidated final device session recommended; if the owner skips it, mark the candidate physically unqualified rather than claiming parity. No emulator. The working ADB 37.0.3 setup is retained.

## Implementation tracking

See [Study V2 roadmap](STUDY_V2_ROADMAP.md). See the [D01 foundation record](STUDY_V2_D01.md) for the implemented host primitives, Android JNI library, reference provenance and remaining qualification gaps. The complete document backends, actual firmware ink transport and migration are not implemented by D01.

## ADR-003: Selective reuse of the complete reader subsystem (D02)

The InkRead native reader, JNI contract and matching Android reader shell are tightly coupled. Reuse them together at the pinned commit instead of rewriting the proven reading path. `study-reader/` is a separate AGPL-3.0-only build with an isolated QA identity; D01 independent MIT library remains intact but is not linked into this candidate. No new repository. See [D02](STUDY_V2_D02.md) for adaptation, safety limits and qualification.

## ADR-004: Reuse published Study learning domain (D03)

Keep the D02 reader and its native ink path unchanged. The original MIT learning domain and codecs are integrated inside `study-reader/` under the combined AGPL application. A new bounded, atomic, unencrypted local snapshot replaces the Android vault and Room integration in this candidate. All shell writes run on a separate worker. Document-level links reuse immutable edition filenames. Exact anchors, migration, transactional notebook metadata, device and complete UX qualification remain open. See [D03 implementation record](STUDY_V2_D03.md) and [learning provenance](../study-reader/STUDY_LEARNING_PROVENANCE.md).

## ADR-005: D04 functional completion and qualification

See [D04](STUDY_V2_D04.md) for the new source-link and layout isolation policy, bounded erasers, durable practice, metadata publication, security evidence and outstanding migration and release requirements.
