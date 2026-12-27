# Study 1.0.0 source and device configuration

| Record | Git tree |
| --- | --- |
| Private D08 signing input | `bd550c44920e944cbfdb779eb587a0bb958ba29c` |
| Public source with local QA configuration | `017f83066e0328f459b00389234dfbce98d5f7c3` |

Only 11 files under `study-reader/study-tests/` differ. The four device runners use the local device binding, the visual contract stores a placeholder, the verifier resolves that placeholder, and five host test modules use a fictional device. All other tracked objects and file modes match, including production Kotlin, Java, Rust, native dependency definitions, resources and build files. Documentation travels separately.

The public tree has a different Git identity. Original evidence stays bound to the private tree. The original D08 exact-tree acceptance check will reject the public tree. This comparison does not grant release acceptance, prove a signed rebuild or transfer an owner approval.

## Running device checks locally

Identify the authorized A5 X independently, then supply its serial only in your private Terminal session. For zsh on macOS, use the following commands before invoking a device runner.

```zsh
read -rs 'VAACHAK_STUDY_SERIAL?Authorized A5 X serial (hidden) '
echo
export VAACHAK_STUDY_SERIAL
```

Use the same device argument when invoking a runner. The serial must be SN followed by 12 alphanumeric characters. A missing, malformed or mismatched binding stops the check. Run `unset VAACHAK_STUDY_SERIAL` afterwards. Keep device logs, receipt JSON and generated local evidence private. Do not commit a populated contract.

The [guide](../STUDY_USER_GUIDE.md) includes 18 unmodified 1404 × 1872 test captures from R4.14 Run B. To verify them, run `shasum -a 256 -c SHA256SUMS.txt` from `docs/study/screens`. The screenshots illustrate workflows and carry no golden acceptance.
