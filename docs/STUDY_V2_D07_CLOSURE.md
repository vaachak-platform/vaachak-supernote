# D07 closure candidate — qualification contract

Baseline: `095f3453dff4c7922b4ffd0cfe185b465d38d418`. This is a closure candidate, not a release or a completed closure assertion. Preserve all D07 gates, Cargo.lock, permissions, immutable imports and original ink. No advisory suppression or coverage-floor decrease.

## Implemented candidate scope

- PDF: fixed-page glyph indices in a versioned locator with exact excerpt validation. Reject stale or invalid indices, text drift, non-contiguous selections and unsuitable viewport states; retain legacy page-only anchors. PDF glyph indices refer to the extracted glyph stream, not raw PDF character indices. No cross-page capture.
- EPUB: bounded endpoint validation after repagination and one-shot first-visible-page selection reconstruction. No cross-chapter or complete multi-page visual reconstruction.
- Ink: read-only bounded layout inventory, no symlink traversal, no decoding or writing of old ink. Legacy stroke coordinates have no sufficient content anchors to authorize relocation. Preserve all partitions. No automatic migration.
- JNI: opaque process-unique typed handles, thread-local ownership, bounded tables, stale/foreign/reentrant rejection. Existing direct-buffer boundary and cryptographic/persistence review still require independent assessment.
- UI: layout inventory, heading/selected semantics and minimum button width; not an application-wide redesign or device accessibility certification.
- Dependencies: original Rust lock and live audit unchanged. Add resolved Maven graph/artifact digests and live Maven OSV gate, registry notice evidence and exact Android PDFium release archive digest. Maven inventory does not cover every Gradle plugin or native binary; PDFium CVE/provenance review remains required. Missing named notices explicitly flagged; legal obligations must be reviewed before publication.
- Performance: 18 timing samples across six checked-in PDF/EPUB fixtures, repeat-render equality and alpha validation. No representative production corpus, startup/memory/cache limit or A5X claim.
- CI: old checks retained; separate Maven/notice and native host coverage jobs, changed JVM line mapping with unmapped lines reported. Native coverage establishes measurements, not a newly invented numeric floor. Shared Sonar report paths assigned per module; actual hosted results must confirm mapping. Five remaining workflow action runtime pins updated without modifying Leisure app code.

## Qualification

Require all seven workflows and every additional job successful; 34 mandatory native tests (previous 26 plus eight), 106 mandatory JVM tests (previous 103 plus three), actual native test count at least 1076, no new ignored tests, no unverified PDFium; old Rust advisory, license, permission, coverage and Clippy gates unchanged. Review new Maven results, notices, native coverage and mapped/unmapped JVM changed lines. Collect evidence and compare to qualified baseline. Any failing or absent evidence blocks closure. Do not auto-merge.

Remaining release blockers: full cross-page selection, safe migration or explicit preservation-only decision for legacy ink, full UX/accessibility, independent native/crypto review, legal notice completeness, native PDFium vulnerability assessment, representative corpus and device performance, production identity/signing/upgrade/physical A5X. Existing owner acceptance did not waive these. New locator formats may not be readable by older builds; downgrade behavior requires D08 qualification. Exact excerpt can be persisted in the existing vault; encryption depends on the existing configured protection path, not this locator change.
