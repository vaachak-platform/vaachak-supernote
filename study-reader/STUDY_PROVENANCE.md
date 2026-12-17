# Vaachak Study Reader integration — AGPL-3.0-only

Source: https://github.com/j-raghavan/inkread.git

Upstream commit: `6711c70004c0485d25e3df9838f625c5c447490f`; tree: `976c8834d775bf03fde1ba1b9a1f389e35c5cadc` (v1.4.1). Original copyright and license notices are retained. Upstream source is included in this directory; local adaptations are identified by Git history and this record. This combined Study reader is AGPL-3.0-only; independent root MIT modules (including Leisure and D01) are not linked into this candidate.

Local changes: isolated QA ID and offline launcher; minSdk 27; manifest permissions and exported components restricted; private immutable PDF/EPUB import; blank PDF notebooks and book-level associations; external link dispatch, public export, dictionary installation and Digest write-through disabled; focus-loss overlay teardown; disabled background scheduler; host notebook render regression; APK/host CI. Network-dependent upstream source remains present for compilation but is not enabled by this app manifest or launcher. Upstream dictionary corpus is not bundled.

Not a final release. The firmware adapter is upstream code, not an independently verified A5X interface. No permission bypass or root. Corresponding-source build commands: `bash tools/study-reader-ci.sh` from repository root, using pinned toolchains and PDFium artifact checks. See `../docs/STUDY_V2_D02.md` and `LICENSES-3RDPARTY.md`.

R3 source-security changes: remove unregistered upstream Home, Daily, Settings and OPDS activities; remove catalog credential persistence and unused cleartext XML; route Home to the Study launcher; declare actual SDK values and isolate task affinity; remove unnecessary reader diagnostics and retain literal failure messages. Original license and attribution remain unchanged. See `../docs/STUDY_V2_D02_R3.md`.

D03 integrates the published MIT Vaachak Study learning domain into this AGPL Study candidate. Exact original source/test blobs and retained MIT notice are recorded in [STUDY_LEARNING_PROVENANCE.md](STUDY_LEARNING_PROVENANCE.md). The native reader and R3 manifest/security corrections remain unchanged. See [D03](../docs/STUDY_V2_D03.md).
