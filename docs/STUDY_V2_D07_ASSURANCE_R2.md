# SN-V2-D07-ASSURANCE-R2 — implementation candidate

Exact input: PR #47, branch `validation/study-d07-assurance`, R1 HEAD
`1ff6c02205e739a3bd9f956427cbb2b267fa7047`. Main baseline
`5f4a9e7a0ba5e65101da211885a3d281e9a7b649`. R1 was owner-accepted
as automated qualification with outstanding findings. This candidate does not
qualify the full R2 functional scope, authorize merge, or authorize publication.

## Implemented in this candidate

- Immutable publication admission: refuse existing leaf symlinks (including dangling
  links), non-directory publication roots and invalid/oversized existing editions.
  Apply the same private-directory check to fresh notebook creation. Reverify
  existing editions; bound the hash stream and open it without following leaf links.
  No deletion/replacement of editions or handwriting; no archive/ink format change.
  Private, quiescent workspace assumptions remain; hostile parent-path concurrency
  is not certified. Five production-source tests run both as standalone Java and
  Gradle JUnit scenarios; mandatory JVM count increases from 121 to 126.
- Exact R1 whole-reader minimum 2891 covered lines and ratio 2891/8543;
  vault 1777 covered lines and ratio 1777/1854; comparable native host minimum
  26179 covered lines and ratio 26179/27699. Preserve all earlier checks.
  R2 mapped executable changed JVM lines must reach 80%; reject absent source
  mappings, empty denominator and inconsistent sums. Report unmapped lines, not as
  covered. These gates use fresh reports in existing reader/JVM/native jobs.
- Report the disposition of the 44 R1 missed UI lines separately; these files were
  not changed in this candidate. Existing unit coverage is not Android execution.
- Verify both pinned PDFium archives, version, target and build flags independently.
  Six previously recorded advisory ancestry/applicability questions remain open.
  No claim that versions or flags establish security clearance.
- Independently reconstruct all eight notice drafts offline from the current pinned
  Git blobs and reference texts, compare exact file inventories and bytes; no legal
  gate clearance. No dependency, build-tool or license pin changes.
- Existing PDFium fixture render retained. Add two independent process starts per
  document with three same-page renders each; compare pixel/glyph identity across
  processes and within runs, record timings and process peak RSS. The host OS page
  cache is not flushed; these are not Rust-cache, app-startup or device SLO measures.
  The local preparation includes five installed technical PDFs, without distributing
  documents. Hosted CI repeats three repository fixtures.

## Outstanding engineering and acceptance

| Workstream | Status |
| --- | --- |
| Continuous selection and persistent visual restore | R1 visible fixed-PDF continuous range preserved. Full EPUB continuous range and simultaneous/persistent visual reconstruction not implemented here. |
| Handwriting relocation | Refuse unsafe guessing; original ink unchanged. Validated anchor mapping and explicit destination relocation still outstanding. |
| UX/accessibility | Existing R1 UX retained. App-wide touch target, typography, contrast and accessibility validation outstanding. |
| Android execution | R1 44-line UI coverage gap still needs actual Android tests; R2 fresh Kover, Android lint/APK and native tests require owner/hosted execution. |
| Security | Publication checks executed. Independent crypto/native review, exact PDFium patch ancestry, linked inventory and device keystore qualification outstanding. |
| Licensing | Drafts reconstructed. Eight package-specific legal decisions, final notices and corresponding-source obligations remain outstanding. |
| Performance | Direct host PDFium and import evidence collected. Representative EPUB rendering, real app cold/warm/cache/memory and physical device execution outstanding. |
| Delivery | Guarded, exact-baseline patch; no merge, publication, push or new branch authorized by this candidate. |

## Local and hosted acceptance

Use the delivered package's exact preflight, then run the Java/Gradle/Rust
checks in the repository on a configured development machine. CI must run
against a committed candidate, not an uncommitted patch, because changed-line
metrics compare Git HEAD. Keep all original seven workflows, eleven jobs,
13 checks, 1085 native-pass floor, 35 mandatory native cases, maximum five
inherited native ignores, existing LLVM, Cargo/Maven, manifest, APK and security
gates. No final acceptance without the remaining evidence above.
