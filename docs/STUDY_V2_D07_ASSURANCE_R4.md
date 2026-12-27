# SN-V2-D07-ASSURANCE-R4 — implementation checkpoint

Status: owner approved the proposed design. This is a preparation checkpoint,
not parity completion or release acceptance. Existing PR #47 remains open
and draft. R3.3 qualified evidence remains the preservation baseline.

The original V1/S04/S05 design and approved SN-S02-UX V1 adaptation are the
source of truth. The new shell groups the six destinations, preserves the
reader-result internal Flashcards route, uses three typography presets, and
adds library catalog search/collections/details and grouped learning routes.
Saved session exit finishes the shell, without stopping the exam clock.
Native reader, ink, immutable admission, scoring, scheduling, learning
serialization, encryption, native dependency pins and existing workflow
coverage gates are unchanged by this checkpoint.

Not yet complete: original per-profile protected admission/isolation,
full reader toolbar/focus parity and contextual Note/Tutor handoff, text notes
and highlight register, original note/ink export and full missing-source
relink behavior, comprehensive Tutor authoring/TOC workflows, and complete
physical visual/accessibility/stylus/performance qualification. The newly
added collection membership and author metadata are not part of the existing
encrypted workspace backup; this limitation is shown in export confirmation.
No scope waiver is implied. No profile controls masquerade as isolation.
No automatic migration, relocation, destructive delete or data replacement
is introduced.

The host and actual Android gates are independent. All previous numeric
floors remain; R4 adds six mandatory JVM checks and an incremental changed
line gate of 80%. Source-only preparation cannot certify Android build or
coverage. The R4 device candidate is opt-in and uses a new application ID,
never an existing QA or personal package. No physical measurements have
been obtained for this checkpoint. Do not merge or publish.

## R4.1 host UI gate remediation (not qualified)

R4 local execution measured 305/681 cumulative, 292/668 R3, and 68/399
R4 changed executable lines. The UI gap is real, not a mapping failure.
R4.1 changes no production UI or reader source. Eleven required API 27
Robolectric tests exercise actual shell controls and synthetic documents,
dialogs, persisted learning, and immutable-source handling. The sandbox
uses a test-only JCA provider with real AES-GCM; this does not establish
physical AndroidKeyStore security. All prior JVM and native coverage
thresholds are retained. The pinned offline SDK jars and resolved test
Maven graph enter the existing OSV inventory, not the production APK.
The Android JVM compile/run, coverage outcome, dependency assurance and
physical checks must still be observed before advancing. Not a release or
a parity closure; original outstanding scope above remains open.

## R4.3 automated UI/UX design-contract qualification

R4.2 actual Supernote evidence: 13/13 integration tests passed, cumulative
701/755 mapped changed lines (92.8477%), R4 445/456 (97.5877%), the three
outstanding R3.2 UI lines hit, and zero unchanged original R1 UI lines
unqualified. These covered-count and exact-ratio floors now remain mandatory.

R4.3 is an automation and evidence collection overlay. Production main
source, native binaries, designs, data storage, and approved scope are
unchanged. The visual variant is separately opt-in, synthetic-only, and
never the normal QA installation. Run the independent unchanged 13-case
physical coverage lane first; then on actual A5X execute the empty
six-destination/three-preset contract, the 13 actual workflows with display
captures, and the real native notebook geometry/tool test. Verify exact
execution, all 58 frames and UI/geometry metadata, APK identities, and
explicitly approved native golden comparisons. The verifier must reject
missing evidence, pixel differences outside specifically approved masks,
and any inferred or automatically blessed golden. Require actual owner
approval of the initial native references after comparing against the
original Study design; existing original images are immutable and are not
pixel goldens for a different renderer. Test implementation compiles in
hosted CI (no emulator/physical claims) and is exercised on the local A5X.

The complete 27-group machine-readable contract retains outstanding UI and
hardware requirements as OPEN. Automated capture/line coverage is not
parity acceptance, and the reviewed baseline may not waive missing
functionality. Original R4 unresolved scope (profile isolation, reader
toolbar and contextual handoff, text notes/highlights/export/relinking,
Tutor authoring and backup completeness) remains explicitly blocking.
Android display capture and synthetic touch do not prove physical EMR,
ghosting or nib-to-panel latency. No commit/push/merge/publication at this
qualification checkpoint.

### R4.3.1 — Visual contract remediation

The actual R4.3 A5 X evidence contained 11 passing and four failing visual
instrumentation cases, 46/58 frame pairs and only five frame contract passes.
The independent physical coverage suite passed 13/13, 701/755 cumulative and
445/456 R4. At measured density 1.412500023841858, 470 primary action
measurements across 40 frames were 84px high (59.469dp), below the 60dp
minimum. Minimum touch-target conversion now uses ceil, with the other
spacing conversion unchanged. The pure presentation checks exercise the
production conversion across nine densities, including the actual A5 X.

Visual captures require four matching real isolated window/layout samples,
then a post-capture identity recheck; the two failed dialog transitions
require actual expected text. Notebook verification waits for attached,
measured, fully visible and stable native controls, performs synthetic touch
of Eraser/Pen/Undo/Redo, then verifies actual accessibility nodes and dark
interior pixels within the four measured tool rectangles. If the palette
remains absent or never lays out, the test fails; no speculative renderer
or firmware change is claimed. Physical EMR/palm/ghosting/latency remain
unqualified. The parser preserves per-test outcomes but rejects every
missing, invalid, skipped or failed test and incomplete evidence.

R4.2/R4.3 measured coverage floors remain mandatory on recalculated exact
source diffs, with a separate >=80% R4.3.1 production change gate for both
JVM and physical execution. Original design contract, 27 OPEN groups,
58 frame IDs, 15 test identities, and 13 independent physical test identities
are retained. No automatic golden acceptance, merge or publication.

### R4.3.1.1 — Secure passphrase control coverage closure

Owner-reported R4.3.1 JVM: cumulative 627/684 (91.6667%), R3 614/671
(91.5052%), R4 390/402 (97.0149%) and R4.3.1 3/4 (75%). Actual missed
repair line is StudyHomeActivity.kt:616, production backup passphrase
EditText initialization. Also R4 measured ratio is lower than historical
388/399 (97.2431%); a hit on 616 predicts R4 391/402 and repair 4/4.
No production source, diffs, or coverage thresholds changed in this overlay.
Host regression traverses all four recovery export/restore actions,
intercepts only synthetic private fixture URI, checks actual secure dialog,
measured minimum-height property, password masking, state saving disabled,
128-character cap, and cancellation clears fields and leaves source/store/
fixture bytes intact. Independent physical settings test adds canceled
protected learning export/restore via the existing isolated intent monitor,
checks actual accessibility password controls and minimum pixel height.
No password entered on device and no screenshot of FLAG_SECURE dialog.
The exact required host suite now includes 12 named tests and >=491 total
JVM; 13 independent device and 15 visual identities / 58 frames unchanged.
No claims of actual execution until local Mac and physical A5 X qualification.


### R4.3.1.2 — Password input configuration order and measured geometry

Owner R4.3.1.1 local run: 491 JVM tests, one failure in
backupPassphraseFieldsMeetMinimumAndCancelSafely at the real password
field minimum-height assertion. The current source applied the pixel
minimum before configuring the password input type. TextView can change
its height mode while configuring single-line input; this is a likely
cause, not independent proof of Android's internal state. Apply the
rounded-up 60dp minimum after password type and filter configuration,
both as TextView minHeight and View minimumHeight. Retain password
masking, secure window, non-saving view state, length cap, safe cancel,
and original data preservation. Keep the existing assertion and add
independent View minimum and actual measured height checks to the same
mandatory test. Require both changed lines (616 and 618) to have real
source-mapped hits in each independent JVM and physical report. No
threshold changes, no new data paths, no engine changes, no new golden
approval. Actual local Mac and A5 X reruns remain required.

## R4.4 consolidated visual remediation checkpoint

The last physical checkpoint (R4.3.1.2) reported 13/13 actual integration cases, cumulative 705/759 and R4 449/460; visual 12/15, 45/58 valid frames, 27 open groups. New implementation uses explicit dialog action and selection-row sizes, true active-window measurement and label agreement, accessible palette touch/cancel and expanded save/reader controls routed through the existing ink-flush Back path. The new proposed dialog width and wrapped reader-control arrangement are not newly approved visual baselines. All original references are retained. The exact incremental executable JVM gate is also hosted; actual Android and JVM lanes are independent. New required counts: 494 JVM total, 15 physical integration cases, 17 visual cases, 61 frames. R4.3.1.2 physical measured floors are additional requirements, not substitutes for prior gates. Actual hardware stylus, panel latency, refresh/ghosting, original-screen parity and outstanding workflows remain unqualified. No merge or publication. No Android execution is claimed from preparation host results.

## R4.4.1 host qualification remediation

Owner R4.4 host report: 82/86 new R4.4 executable lines (95.3488%); historical cumulative R4 floor failed at 473/487 versus 388/399. At the same denominator 474 covered lines are required. Add actual default-scale native selection list dialog interaction, measured rows and selection callback; extend actual persisted practice result test through Question bank history, answer review, history hide, and unchanged saved attempts. Minimum total JVM tests 495 (13 named Home UI and 3 named chrome tests). No production files or coverage ratios are altered. Android execution and updated coverage not claimed before local qualification. Existing physical and visual cases, source and security gates remain unchanged.

### R4.4.2 palette lifecycle remediation — pending Android qualification

R4.4.1 owner evidence: 14 of 15 physical integration tests passed; native notebook
control qualification failed because the expanded children were attached yet
the parent palette had no non-empty placement or actual globally visible bounds.
The suspected cause is synchronous EPD reattachment within a parent layout
traversal. The production coordinator now observes non-empty measurement, posts
the mutation, rejects superseded/detached work and waits for the new attached
layout before persisting position or repainting. The EPD remove/add is retained;
native document and ink engines are untouched. An attached-hierarchy host test
guards against removal during traversal and verifies actual visible controls.
All 15 integration cases and 17 visual cases / 61 captures remain required;
all prior thresholds remain in force, plus an independent 80% R4.4.2 host and
physical changed-line gate. Separate fresh QA package suffixes prevent replacing
any prior QA app. Owner approval of golden images, real stylus and performance
qualification and final parity remain outstanding. No release or merge authorized.

## R4.5 — visual instrumentation reliability checkpoint

The R4.4.2.1 physical qualification (15/15; 833/885 mapped cumulative lines)
and successful provenance remain historical evidence for that exact candidate.
The resumed visual attempt yielded five of seventeen passes and three identical
all-black screenshots, not visual evidence. All 27 approved-design groups stay
OPEN until actual capture, full parity review and device acceptance.

R4.5 retains the 17 mandatory visual scenarios, 61 original frames and all
existing engineering thresholds; it adds two real shell capture preflight
frames (63 total). The capture backend rejects blank/insufficient-contrast
pixels in both activity and active-dialog crops, checks package ownership,
preserves secure-window behavior and records its platform screenshot backend.
The verifier independently decodes raster bytes and rejects identical pixel
hashes for known distinct states. Each visual scenario runs individually;
failures and bad frames stop further execution. Earlier captured files must
not change. A new validated run identity isolates each new opt-in QA build.

The changes are test, QA orchestration and evidence verification only. No
production reader, handwriting, learning store, UI or native implementation is
claimed changed or newly qualified. The original approved Study design and
SN-S02-UX V1 remain normative; the R4.4 parity ledger's known missing production
features and all physical stylus/e-ink performance requirements remain open.
A successful 63-frame capture is a candidate for review, not owner approval,
not a completed implementation of all outstanding UI features, and not
authorization to close PR #47.

### R4.5.1 physical input transport checkpoint (not release acceptance)

R4.5 diagnostic AGP XML records 13 of 15 physical tests passing, with two failures in native palette interaction. Both failure records show the collapsed Tools control attached, visible, clickable, and laid out at 105 × 105 physical pixels; corresponding device logcats record two InputDispatcher motion drops at gesture timing. The exact vendor drop reason remains unidentified. A successful injector call in R4.5 did not prove actual input delivery.

R4.5.1 changes QA instrumentation, not production reader behavior: shared accessibility initialization, focused target window checks, one real platform-injected gesture with passive actual Window.Callback delivery/consumption evidence, independent accessibility ACTION_CLICK activation, and a fresh isolated targeted two-test preflight before the original full 15-case suite. The callback forwards the original event exactly once; no direct view-click, synthetic drawing, security flag removal, or event-delivery bypass is allowed. The preflight and full suite have separate package identities, and the visual gate verifies the preflight receipt. A firmware rejection remains a blocking result; no inference of genuine EMR/stylus or visual parity from injected finger events. Original design contract, historical coverage floors, all 17 visual scenarios and 63 frames remain mandatory. No design deviation, merge, or release accepted.

## R4.6 — consolidated original-design remediation checkpoint
Actual R4.5.1 evidence: targeted transport 2/2, full device 15/15, visual 16/17 and 62/63 captures. The notebook screenshot failed both platform backends, despite successful semantic test execution. No native golden approval or genuine EMR/latency qualification follows from those results.
R4.6 changes the shared Home layout, dashboard, catalog and Settings hierarchy, learning review and active exam presentation, and reader page-jump chrome. Source IDs stay exact and document/ink persistence and renderer are not modified. Display fallback labels are not source identity changes. Android visual retry remains bounded and independently validates real platform rasters; no synthetic fallback. Source-bound changed-line coverage verifies the new scope and surviving prior lines, with cumulative gates kept and explicit old-line replacement ledger.
All 27 original requirement groups remain open until actual evidence, comparison against the original reference and explicit owner decisions. No change to approved product scope, no invented profile or unsupported workspace/backup feature. Original V1 references and SN adaptation remain authoritative; missing source design evidence or necessary variations must be adjudicated, not assumed accepted. R4.6 has not run on the A5 X yet. No release, merge, or publication authorized.
