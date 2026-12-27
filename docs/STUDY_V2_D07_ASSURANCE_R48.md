# SN-V2-D07-ASSURANCE-R4.8 — native reader and notebook display lifecycle
Status: implementation candidate; no design or final physical acceptance.

The R4.7 physical panel inspection failed notebook-canvas visibility, reader controls and
palette restoration. Expanded palette and Pen/Eraser icons were visible. A blank new notebook
by itself cannot distinguish a functioning blank canvas from a missing rendered page.

- Main reader controls retain existing rows, controls, captions, actions and target sizes in a
  measured bottom-docked in-window modal layer. This avoids a focus-stealing Dialog for the
  main controls. Real editing/subdialogs remain dialogs; Back first dismisses the controls,
  and Save & back continues to use the durable reader exit.
- The reader surface and palette remain mounted below that modal. Background accessibility
  is suppressed only while controls are open. On leaving the modal, the existing palette
  reattach/settle protocol is used without rebuilding the selected tool.
- A revision-bound recovery coordinates modal, focus and foreground events. It releases
  Pen writability while controls are active, finalizes pending pen points, rearms autosave,
  and defers the current-page native policy repaint until the UI and stylus are idle. No
  extra refresh is added to the pen MOVE path. Native Rust/PDFium/JNI persistence is unchanged.
- Existing Android scenarios now assert same-window controls, repeated reopen/dismiss,
  exact palette geometry, native committed synthetic ink survival and reopen. The independent
  screenshot preflight requires a distinct central synthetic native mark as well as all
  prior palette geometry, raster and activity/window checks. The synthetic mark is not
  genuine physical handwriting evidence. The real pen probe remains separate.
- Historical coverage scopes retain original line-identity ledgers. Surviving lines are mapped
  to the current exact sources; replaced/deleted lines are not credited as surviving hits.
  R4.8 has its own exact changed-line diff and independent minimum 80% host and Android gates.
  All previous measured floors and original reference bytes are retained.

No claim of full approved UI/UX parity or real E-Ink panel refresh improvement until actual
Supernote qualification, stylus, partial erasure, accessibility and performance evidence,
and explicit design acceptance. PR #47 remains open/draft; no commit, push, merge or release
performed on the owner's checkout. No production package or existing document changed.
