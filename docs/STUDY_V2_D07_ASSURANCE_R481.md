# SN-V2-D07-ASSURANCE-R4.8.1 — Native lifecycle integration and qualification

R4.8 local reported 73/117 executable lines (62.393%), with 41 missed in
ReaderActivity and three missed around the actual Reader controls. Earlier
coverage gates passed. The R4.8 implementation and original approved design
are retained. No physical acceptance or visual baseline changes are inferred.

R4.8.1 makes narrow hardware boundary calls overridable solely so the
host integration fixture can instantiate the real ReaderActivity, exercise
actual UI, modal/accessibility, focus, pause/resume and engine recovery,
including recovery after a synthetic hardware exception. The production
activity retains the same JNI, firmware, native page policy and rendering
order. The test fixture is not a manifest component, and uses no real data.
Existing Reader controls tests now drive actual scrubber/chapter widgets.
The fixture cannot prove native rendering or ink visibility; the existing
physical API 27 and visual contracts remain mandatory.

The exact R4.8 production diff is regenerated from the R4.7 base including
R4.8.1 changes; the original scope and mapped line identities are retained
in the qualification package. Same >=80% gate; no exclusions or lowered
historical thresholds. New host suite is mandatory by exact method name.
No PR merge, publication, release or design parity closure is authorized.
