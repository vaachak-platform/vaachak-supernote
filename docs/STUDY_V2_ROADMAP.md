# Study for Supernote — V2 roadmap

Status as of 2026-12-19: D00 complete (PR #35); [D01](STUDY_V2_D01.md) CI-qualified (PR #36); [D02-R3](STUDY_V2_D02_R3.md) CI-qualified and merged (PR #37); [D03 learning and shell candidate](STUDY_V2_D03.md) CI-qualified and merged (PR #38); [D04 consolidated candidate](STUDY_V2_D04.md), merged and CI-qualified (PR #39); [D05-A](STUDY_V2_D05_A.md) merged and CI-qualified (PR #40); [D05-B-R1](STUDY_V2_D05_B.md) merged and CI-qualified (PR #41); [D05-C](STUDY_V2_D05_C.md) merged and CI-qualified (PR #42), revised scope owner accepted; [D06](STUDY_V2_D06.md) merged and CI-qualified (PR #43), outstanding scope transferred to D07 without waiver; [D07](STUDY_V2_D07.md) partial consolidated functional and qualification candidate, hosted qualification pending. D07 automated integration qualified (PR #44); D07-CLOSURE executed, merged and qualified (PR #45, `7293084210ee1cbe670c113d049adda3873b9d67`). [D07-FINAL](STUDY_V2_D07_FINAL.md) merged and automated integration qualified (PR #46, `5f4a9e7a0ba5e65101da211885a3d281e9a7b649`); [D07-ASSURANCE](STUDY_V2_D07_ASSURANCE.md) consolidated partial candidate, hosted qualification and remaining release obligations open. Physical qualification remains open. See [architecture](STUDY_V2_ARCHITECTURE.md).

## Retired development path

SN-S01–SN-S02-A7 and B0 are retained as legacy source and evidence. B0 screening rejected the three tested conventional drawing paths; InkRead physical comparison supports the new direction. A7 never achieved final integrated acceptance after R3.1 (5/7 final device tests). No Supernote Study release was published from this branch. The earlier SN-S02-B1–B5/C plan is superseded. Owner confirmed that legacy work was archived and local cleanup completed in D00. Android Study v1.0.0 and Supernote Leisure releases remain unchanged.

## Active milestones

| Milestone | Scope | Exit evidence | Status |
|---|---|---|---|
| SN-V2-D00 | Architecture decision, repository documentation, archive legacy work | Docs reviewed/merged; verified local archive; clean main | Complete — PR #35; owner confirmed archive/cleanup |
| SN-V2-D01 | Rust workspace, JNI, reader/device foundation, dependency provenance, build CI | Host/Android builds; API 27 and ABI checks; accessible firmware interface and lifecycle verified where possible | Complete — PR #36; six workflows passed; physical transport unqualified |
| SN-V2-D02 | PDF/EPUB native reading, bounded cache, prefetch, direct annotations, notebooks, note identity and migration | Automated document/ink/persistence/security/compatibility regression | Integration candidate accepted — PR #37; exact anchors, precision eraser, reflow and migration outstanding |
| SN-V2-D03 | Lightweight application shell, Home, Library, Notes, Practice, Exams, Offline Tutor, Planner, Settings | Automated functional and visual checks; no slow learning operations on reading/ink path | Integration candidate accepted — PR #38; complete UX parity and visual qualification pending |
| SN-V2-D04 | Consolidated quality, functional completion, migration, performance, license and security qualification | CI green, no lowered gates; report measured vs proposed performance; optional one consolidated physical acceptance session | Merged and automated integration accepted — PR #39; explicit release blockers remain |
| SN-V2-D05 | Data integrity, recovery and migration | Non-destructive recovery, validated backups, migration compatibility | D05 closed within owner-approved supported V2 scope (PR #42); historical migration, historical annotation conversion and excluded application state deferred; D07/D08 requirements retained |
| SN-V2-D06 | Functional and UX completion | Anchors, reflow relocation, accessibility and UX | Merged and CI-qualified (PR #43); owner accepted transfer of outstanding functional and UX requirements to D07 without waiver |
| SN-V2-D07 | Remaining D06 functionality and integrated quality, security and performance | Reader coverage, native audit, corpus, performance and pinned Actions runtime maintenance | Partial candidate: multiline EPUB endpoints, EPUB admission integrity, reader Kover gate, full registry audit, Rust CodeQL and host timings; remaining requirements explicitly open |
| SN-V2-D08 | Production and release qualification | Signing, upgrade and physical A5X | Pending |
| SN-V2-R01 | Signed APK and publication | Correct license/notices/corresponding source, signatures and checksums, release notes, explicit physical qualification status | Pending |

## UI requirements carried forward

D01 monochrome high contrast; D02 enlarged typography and 56dp targets; D03 responsive persistent navigation with focused workspaces; D04 real continue reading and daily plan; D05 accessible library search/filter/progress; D06 fast PDF/EPUB reading and manual refresh; D07 notebook-centric notes; D08 dominant pen workspace with persistent tools and dual erasers; D09 focused flashcards/exams; D10 offline curriculum and planner; D11 appearance/refresh/local settings; D12 physical-device and visual qualification. No decorative animation or unsolicited keyboard. Direct EPUB annotation and reflow-safe anchors are additional V2 requirements.

## Delivery discipline

Use existing repository, separate rewrite branch (suggested `feat/study-rust-rearchitecture`), no new repo. Preserve historical work off main in a recoverable local archive. Do not publish unverified old Study port or alter Leisure. Use automated qualification and larger consolidated deliverables; do not require repetitive owner testing. Record blockers and unverified claims. Do not claim native-speed or release-ready without supporting measurements. Licensing is decided before importing any AGPL implementation, with separate Study scope and preserved original notices. Each milestone updates this roadmap and records exact source/dependency revisions, test evidence, residual risks and release qualification state.

D05-C, D06, D07 and D08 use consolidated implementation packages and one integrated review/PR per milestone where feasible. Historical migration cannot be silently waived; a separate authorized source export or explicit owner scope decision is required.
