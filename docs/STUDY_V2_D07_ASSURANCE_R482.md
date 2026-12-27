# SN-V2-D07-ASSURANCE-R4.8.2 — Explicit durable save and actual modal action qualification

R4.8.1 host coverage 115/123 (93.4959%), all other host floors and both
instrumentation APK pairs passed. Physical notebook preflight passed; the
PDF route stalled on Save & back for 90 seconds. The subsequent cleanup
closed the Activity immediately; no ink flush error is present in the
provided tagged diagnostic log. EPUB was not reached. The exact original
accessibility node delivered is not recorded.

Both visible Save & back actions now request the same explicit durable exit,
separate from platform Back's dismiss-modal behaviour. Closing is claimed
before overlay dismissal; duplicate actions do not queue another save.
Firmware writing is suspended while closing; on persistence failure the
Activity stays open, retains its native document and restores capture and
palette. The native save operation is unchanged, with only a narrow boundary
for host integration tests. No document or handwriting format changed.

The physical menu action resolves the actual measured modal descendant,
checks matching foreground accessibility bounds, refreshes and verifies the
node before invoking exactly one action, then retains the original 90-second
actual Activity destruction and engine termination assertions. No fallback
to direct callbacks, retry or physical timeout extension. New host integration
exercises the real Activity/controls, modal Back, failed persistence and
explicit retry with duplicate action rejection.

All existing gates, exact historical scopes and original design references
are retained. The R4.8 production scope remains the full R4.7-to-current diff.
Physical and visual qualification are mandatory; no closure, merge or
publication is authorized.
