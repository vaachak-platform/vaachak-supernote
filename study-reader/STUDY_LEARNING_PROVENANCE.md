# D03 learning source provenance

Source: `vaachak-platform/vaachak-study` v1.0.0, commit `25c3b36ed014c682a748b239184a18221e38dc24`. The source bytes were recovered from the archived port and compared with the Git tree at the published revision. The upstream MIT license (Copyright 2026 Piyush Daiya) is included verbatim as `app/src/main/assets/study-license/VAACHAK-STUDY-MIT.txt`. No changes to the upstream repository. The combined Study reader application is distributed under AGPL-3.0-only with retained MIT notices for reused components. No copied Android UI, vault, Room, encryption, or AI modules.

The source paths below are `core/src/{main,test}/kotlin/org/vaachak/study/core/vault/` in the upstream project; copies reside under `app/src/{main,test}/java/org/vaachak/study/core/vault/`. `ReaderSourceAnchor`, the local exceptions, local anchor codec, transaction store and native UI are new adaptations. The `LearningWire`, `TutorLedger`, and `TutorEvidenceModels` changes clarify that storage is not encrypted; `TutorEvidence` drops the vault session extension; `TutorPlanModels` drops the unused vault session launch abstraction; `TutorCoverageTest` adapts its edition fixture to the local content-addressed library.

| Source file | Original Git blob SHA-1 | Integration |
|---|---|---|
| `ExamLedger.kt` | `f9e76a60aed9d4c3baf1adf4db787b95fda7e955` | Exact copy |
| `ExamModels.kt` | `41e783c07160079a7e0c2907ffd12a7c0eb31d9f` | Exact copy |
| `ExamWire.kt` | `2ea545084a66da038de0e549f4d56c6bdd205c31` | Exact copy |
| `LearningImport.kt` | `5206f8920c16c12fd22c9fe6bed464fc8a6d4fee` | Exact copy |
| `LearningLedger.kt` | `b5f362f9e39679b546844c40d795c66e8c07be3f` | Exact copy |
| `LearningModels.kt` | `7e0172fa087212f6f6448adc214331e3fc56adae` | Exact copy |
| `LearningWire.kt` | `a97bd23abdf1ce923c06e850a9f85c9741048ad7` | Adapted |
| `TutorDiagnosticHistory.kt` | `7387e9e57a2824cec67ad75f80ac78fe8ff51a29` | Exact copy |
| `TutorEvidence.kt` | `9434ea2a1423a8c4cf5e7daf10624e905bc05d07` | Adapted |
| `TutorEvidenceModels.kt` | `3294b402827b1e4ab89a9d91c9906cf19898937b` | Adapted |
| `TutorGraph.kt` | `807eaa5295ae26f635ff9e22906430312985ec1d` | Exact copy |
| `TutorLedger.kt` | `caae2ad1653ee5195a2b5cfe281a6874a805af02` | Adapted |
| `TutorLessonAction.kt` | `e319aa0b825a32d510d78f14e7203c355794b67c` | Exact copy |
| `TutorLessonProgress.kt` | `30d4c073568c38b3445dd4f5dc8210ccae8eebee` | Exact copy |
| `TutorModels.kt` | `c3a7f1e337dea83db10e3eecf2f54db8e0156513` | Exact copy |
| `TutorPlanCarry.kt` | `804c23e49b66d2b051a851054e64aaa3427cc4e9` | Exact copy |
| `TutorPlanEngine.kt` | `f6f876ca63e4d0bec5da7b2f0f31a4acee17f4f3` | Exact copy |
| `TutorPlanModels.kt` | `2f3b1eb18ee10c3290727582f6ef5b82754f7834` | Adapted |
| `TutorPlanProgress.kt` | `903f66abe4b550dbbb17e0aed0a52d9c3aa7b1b5` | Exact copy |
| `TutorPlanSources.kt` | `737838f6bada2904cfba5408aaecadb439aa47c8` | Exact copy |
| `TutorPlanningLedger.kt` | `6659da0a8fb0c03b8d0672712e9f9c16c2f7b7e4` | Exact copy |
| `TutorPlanningWire.kt` | `177d73a0d3d2fea53e9d48f8ad4e0f0a5aab06e9` | Exact copy |
| `TutorWire.kt` | `f606dbced44dbf40bf4ea6d1bdc0bd28e984dbe6` | Exact copy |
| `TutorWorkspace.kt` | `fe3ffb194d8cf03ff16a2d34896733eaed7a41f3` | Exact copy |
| `ExamEngineTest.kt` | `844d7074026a40f188c7d60df0218262510542c1` | Exact copy |
| `LearningEngineTest.kt` | `0c3002c2a719b43aac7da13fe56d571bad792369` | Exact copy |
| `TutorCoverageTest.kt` | `436f495bee63987a47bcc7c1221a18dd9d97cc27` | Adapted |
| `TutorEngineTest.kt` | `106f6a67de048487016b10c9b72afeaaf863ef1c` | Exact copy |
| `TutorPlanningTest.kt` | `7f3c5f7365765c5f7d2e449441d9c74925f0683f` | Exact copy |
