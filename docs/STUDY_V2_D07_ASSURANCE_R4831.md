# SN-V2-D07-ASSURANCE-R4.8.3.1 — Modal dismissal during pause
PR #47 remains staged, not ready to merge.

R4.8.3 compiled on the owner's Mac and ran 512 JVM tests, with one failure:
`StudyR481ReaderLifecycleHostTest.actualReaderControlsFocusResumeAndRecovery`.
The failure at line 160 is a real existing UI contract, not a tolerance issue.

When the activity pauses, dismissing the reader controls records the modal close
in ReaderChromeLifecycle, which returns false to suppress foreground recovery.
R4.8.3 incorrectly used that return value to skip palette synchronization too.
The actual palette remained invisible and excluded from accessibility on resume.

R4.8.3.1 records the transition, unconditionally synchronizes palette visibility,
then permits only foreground recovery to trigger engine/display work. Paused
pen writes remain prohibited; stale recovery tickets remain invalid. The actual
host regression is retained and now asserts the visible/accessibility state
during the modal, after pause dismissal and after resume. The standalone Java
production helper is exercised directly by the existing lifecycle regression.

No changes to approved design, native render/ink hot path, persistence, dependencies,
security thresholds, or prior physical/visual gates. Historical line identity is
remapped against the exact source; the original manifests and scopes remain archived.
The new exact staged candidate requires a fresh complete host run and physical
Supernote integration/visual/stylus qualification. Previous failed results are not
accepted as passing evidence.
