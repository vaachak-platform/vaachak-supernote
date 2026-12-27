# SN-V2-D07-ASSURANCE-R3 — functional implementation candidate

Exact approved R2 baseline: PR #47, branch `validation/study-d07-assurance`,
`4d56020dc84d9fd355b621fda60d132c8d3fe07b`. All 13 checks passed on
R2. No dependency, native format, publication, handwriting format or original
document changes. This candidate is not final R3 engineering closure.

## Functional changes

- Add continuous *visible EPUB capture*, using the same existing pages-v1
  excerpt envelope and immutable edition. Start uses selected text through the
  end of a visited page, intervening pages use the full native visible selection,
  and finish uses the selected prefix. Require exact native pin edge identity,
  native reconstructed text equality on the same page, ordered source positions,
  consecutive visited page numbers, unchanged edition/view/layout, and the
  existing eight-page/4096-byte/8192-locator bounds. Reject incomplete, foreign,
  out-of-order, unanchored, cropped and ambiguous captures; do not infer unseen
  logical publication text or allow blank/unanchored pages to be skipped.
- Retain source highlight boxes across repaints and revisits within the same
  document and layout. Offer opening all captured fixed PDF pages, restore the
  first segment, and validate each subsequent segment only when its page is
  current. Reuse single-page PDF/EPUB highlight boxes under identical layout
  identity. Layout or edition changes clear cached boxes. They are never ink.
  Full EPUB multipage visual reconstruction across repagination is not provided.
- Exercise the R2 defensive publication stream length exception on the actual
  hash-stream path, including synthetic no-progress, invalid-count and over-limit
  inputs; no extra publication data persisted.
- Preserve mandatory 126 R2 JVM tests and increase the R3 mandatory floor to
  137; all-suite floor 456 (445 R2 plus 11 new tests). Seven standalone Java
  scenarios and four Kotlin draft scenarios. Exact R2 whole-reader floor
  2909/8550 and retained vault/native floors; 80% mapped executable JVM changed
  lines on both new R3 and cumulative R2 patches. No filtering or denominator
  exclusions. Preserve R1 UI ledger via exact R2-to-HEAD diff mapping; any
  replaced/deleted identities remain unresolved, not counted as covered.
  New UI interactions require actual device coverage; JVM tests alone cannot
  close them.

## Validation limitation / outstanding blockers

Preparation ran the actual seven Java regression scenarios, five R2 Java
scenarios, original import smoke, and coverage parser tests. Kotlin/Gradle,
Rust and Android device toolchains unavailable in preparation environment.
The Kotlin controller integration and Kotlin draft tests must compile and
execute locally/hosted before this candidate can be accepted. Fresh Kover
thresholds are not measured in preparation; if the new UI coverage pushes
either changed-line gate below threshold, do not amend thresholds or push
an unqualified candidate. Add meaningful execution coverage.

Still open: content-anchored handwriting relocation (old coordinate-only
strokes preserved and never mapped by guess), full EPUB saved-range visual
reconstruction after repagination, actual Android execution of all 44 R1 UI
lines and all new UI paths, wider UX/accessibility qualification and lint
disposition, independent crypto/native and keystore review, six PDFium
ancestry/applicability questions and linked inventory, eight package-specific
legal decisions and final notices, representative app/cache/memory performance
and physical-device qualification. Existing security and license checks and
all 13 checks remain required. No merge or publication authorized.

## R3.1 targeted coverage remediation (not yet qualified)

The owner reported 127/200 (63.50%) cumulative and 114/187 (60.96%)
R3-only changed lines on the previous staged R3. All 73 missed changed lines
were in ReaderActivity/LassoController. No coverage threshold or scope changes
are permitted. The Android shell delegates native EPUB round-trip and two-stage
engine/UI draft orchestration, and fixed/EPUB overlay restoration validation,
to production Java logic. Nine new host regression cases exercise actual
production orchestration through synthetic JNI boundary responses, including
stale callbacks, native mismatch, layout changes and failed restoration.
Mandatory JVM count is now at least 146 and total at least 465. Keep all earlier
R1/R2/R3 floors, original R1 line identity ledger, and all 13 existing checks.

The normal QA APK ID and default CI dependencies remain unchanged. Explicit
`-PstudyDeviceQa=true` creates a separate debug-only app ID
`org.vaachak.supernote.study.readerqa.r31deviceqa` and enables Android-test
coverage. The opt-in instrumentation-only AndroidX runner is pinned to 1.5.2;
not part of the default app runtime, publication, or default dependency
inventory. The physical test runner also uses the already pinned JUnit 4.13.2.
Two initial instrumentation cases use repository synthetic PDF/EPUB
publications, actual JNI and the reader's real restoration and dialog action
paths. Test-side reflection invokes private UI actions instead of simulating
physical stylus gestures. Verify the base APK separately; Android reports are
separate evidence, never a substitute for the mandatory hosted JVM gates.
A dedicated physical package must not already exist; never clear, uninstall or
update the owner's existing app. Do not read or copy their personal documents.
The device must run API 27+ and advertise arm64-v8a userspace support.

Preparation compiled and ran the nine production Java cases, original seven R3
cases, five R2 cases and immutable-import smoke. Kotlin/Android SDK and attached
Supernote unavailable in the preparation environment. Fresh host Kover ratios,
Kotlin build, opt-in device dependency resolution, instrumentation compilation,
actual device execution and physical pen/ghosting checks are not claimed.
The initial two instrumented scenarios do not close all original 44 UI lines;
retain the line ledger, report actual Android coverage, and qualify remaining
paths later. No commit, push, merge or publication authorized.

## R3.2 — exact measured coverage remediation (not yet qualified)

R3.1 owner evidence recorded 3068/8743 whole-reader, 1777/1854 vault (1777 covered, 77 missed), 177/227 cumulative mapped changed lines
(77.9736%), and 164/214 R3-only (76.6355%). Raw uploaded Kover XML agrees;
all 50 missed changed lines are in ReaderActivity and LassoController.
R3.2 consolidates excerpt menu label/dispatch policy into one typed production
model, preventing cross-format command mismatch. It also routes canonical
multi/single PDF targets, PDF page indices, EPUB pins/ranges and range-to-pin
fallback through the existing overlay controller. Unknown or failed targets
leave no stale highlight; native range validation and immutable edition
matching remain intact. The Android sheet retains its validity check and
callbacks, source target consumption, no-overlay-on-layout-change behavior,
physical QA isolation and physical QA test cases.

Eight new host regression cases run actual menu/restore policy with synthetic
native-boundary responses. Earlier tests and notice/security/native gates
are retained. Mandatory JVM floor is 154; all-suite floor 473. The coverage
mapper and both 80% gates are byte-for-byte unchanged. A separate preparation
Java debugger line-hit observation measures execution of the two new/changed
Java classes; it is not the Android Kover metric and never substitutes for
fresh Kover. New Kotlin/Gradle and physical execution remain owner-side gates.
No commit, push, merge, release or publication authorized. Keep the original
R1 UI line ledger and qualify remaining physical UI/pen paths separately.

## R3.2 actual qualification checkpoint; R3.3 isolated physical follow-up

Owner-supplied checksum-verified R3.2 evidence, exact staged 27-path candidate:
154 mandatory and 473 total JVM tests, no failures or skips. Fresh raw host
Kover counts: reader 3128/8778 (35.6345%), vault 1777/1854 (95.8468%),
cumulative R2 changed lines 237/282 (84.0426%), R3 changed lines 224/269
(83.2714%). Two actual Android integration tests passed on Supernote A5 X,
API 27, ARM64. Android changed-line coverage was 243/299 (81.2709%);
42 of the 45 host-missed changed UI lines were exercised in the device lane.
The three remaining lines are LassoController fragment and continuous-PDF
dispatch (446, 447) and ReaderActivity clear-all-drafts callback (290).
These are separate measured lanes, not a combined coverage gate. The original
44-line R1 ledger retains 43 unqualified lines (10 replaced/deleted and 33
unchanged). Replaced lines cannot be credited as covered.

R3.3 adds four opt-in physical tests to the two successful cases: actual
three-page continuous PDF return to Home, fragment and continuous-draft
rejection/clear, stale dialog/zoom refusal, and accessible Home form
Save/Cancel at both text sizes. The physical package is now
org.vaachak.supernote.study.readerqa.r33deviceqa. Production main code,
default app identity, workflows, dependencies, existing JVM/native thresholds,
and all original documents and handwriting are unchanged. Test reflection
and Android accessibility actions exercise real code, not physical pen
gestures. R3.3 requires fresh owner-side host and physical execution;
preparation does not certify six device tests or their coverage. Keep the
original ledger and report any still-unqualified lines, including replaced
identities. Separate manual stylus, repagination/ink behavior, performance,
accessibility, and integrated assurance review remain necessary. Do not
commit, push, merge or publish on the strength of this preparation.
