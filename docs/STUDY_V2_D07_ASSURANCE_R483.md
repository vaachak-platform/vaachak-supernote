# R4.8.3 modal accessibility and palette restoration

R4.8.2 passed the real Supernote 15-test physical suite and achieved 93.3775%
R4.8 changed-line coverage. Its 63-frame visual run stopped at the notebook
reader sheet: an actual captured active accessibility tree exposed background
palette controls and the raster showed the palette partially beneath the sheet.
Twelve previous scenarios completed all their frame checks; the thirteenth
instrumentation method passed but its frame check failed. Four subsequent
methods did not execute; 59 valid captures do not establish design approval.

While the real Reader controls sheet is open, the tool strip stays measured
and attached but invisible and inaccessible; stale palette callbacks are
rejected. Closing restores the existing live strip without changing selection,
placement, orientation, expansion preference or native ink state. The existing
serial durable-save route and redraw/recovery path remain. No changes to
native reader, pen MOVE/rendering or data formats.

The same real Android notebook, PDF and EPUB integration methods now verify
modal isolation in the active root (including unique Save & back in the
measured sheet), and the PDF and EPUB each exercise dismissal/restoration.
The independent preflight first checks the existing notebook stroke capture,
then runs these actual two methods capturing all three Reader controls
frames, with exact independent receipt, original coverage and visual checks.
The full 17-test/63-frame visual matrix runs only if all preflight stages pass.
No approval or physical display/EMR/performance claim is inferred from
framebuffer results. PR 47 remains open; all approved references and existing
engineering gates preserved.
