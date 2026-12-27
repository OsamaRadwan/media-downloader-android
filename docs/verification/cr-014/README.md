# CR-014 verification data

Media Downloader 2.3.0-dev (87) has two separate sets of results. The first six records describe the [original proof](../../CR-014-REPORT.md) on `b1a31361`. The [HMD follow-up](../../CR-014-PHONE.md) covers the physical tests, intermediate builds and the installed update `261d075c`. The [Android guide](../../../tests/android/README.md) explains how to repeat the checks.

Run both offline checkers from the repository root with Python 3.10 or later and assertions enabled.

```powershell
python -B tests/android/verify_automatic.py
python -B tests/android/verify_phone.py
```

The first command verifies the six original records. Pass `--apk` to that checker only with the archived original binary. The second checks the phone record. Use `--apk` with the archived `261d075c` binary and `--sources` only from its matching source tree. The setup redesign changed both inputs. Neither command contacts a device or replays live requests.

| Data | What was measured |
| --- | --- |
| [Acceptance](acceptance.json) | Android 10 and 15 emulators and the physical HMD. New packages, owner and control changes, optional definitions, recovery, local calibration and transferred profiles. |
| [Timing](timing.json) | Separate downloader process restarts, warm viewer and moving feed. A six-press setup sequence and its next series also have a replay of the actual method choices. The separate 30-item Android 15 comparison uses 100 extra registrations and waits for the previous clipboard preview to close. |
| [Scale](scale.json) | The same application with additional registrations. Index and access costs, idle observations, CPU and memory snapshots and end-to-end gallery saves. |
| [Source windows](sources.json) | Isolated Android 10 windows for the four built-in sources. A successful intake here shows that the selected item reached the queue. The offline social fixtures do not establish availability, quality or resolution from live services. |
| [Screens and routes](layouts.json) | Display and navigation changes, permission loss, duplicate protection, manual sharing and Android destination handling. |
| [Companion probes](probes.json) | A test package built with the application classes, its own namespace and synthetic data. Process termination, schema migration, receipt recovery, offline transfers, media and windows. Only the companion is upgraded within this test. The manifests differ by notification permission between the two API pairs. Both pairs have identical DEX bytes. The earlier helper identity is retained for the observer used during import. |
| [Physical follow-up](phone.json) | HMD phone checks on all four apps, synthetic gallery files, controlled wrong-item tests, intermediate failures, final Android 10 regressions and cleanup. |

## How to read the records

- The first three files describe the signed application. Read the `columns` in each document before interpreting arrays. A successful item includes the predetermined fixture item, job, dimensions, bytes and SHA-256. Other outcomes end after the dispatched actions. Counts exclude any earlier development build and the separate interrupted installation.
- Android records job numbers per installation. Item numbers and digests must be distinct across the counted runs. The gallery chooses a numbered picture before any sharing. On device the driver compares the intended owner, the exact grant, the reader, expected file name, dimensions, identifying pixels and hash. The archive checker can verify internal consistency, uniqueness and the recorded hashes. Rechecking bytes requires the original files or a new Android run.
- `documents` stores digests of test profile files. The cross-device pair must share the exact portable digest. The receiver’s `feedShareUs` entries preserve local Share times in microseconds for replaying the switch from an anchor to a live selector. The receiver must rediscover the first two viewer targets before using a static location and the first two feed controls before using an anchor. Test registration, settings and display changes are performed by the driver. The application chooses all source and destination controls.
- Timing triples give the sample count, median and nearest-rank 95th percentile. Times are in milliseconds unless a field indicates a different unit. Empty arrays mean that the phase did not run. `firstCold` in the driver describes the first control's local calibration state. A process restart has its own independent check based on Android process IDs.
- A step's `local` includes live verification. `lookup` and `validation` overlap that interval. `action` measures dispatch. `discovery` counts full control searches. `totalWalks` also includes bounded owner checks. Request totals count a shared start time only once when discovery changes from Share to More. A missing control can cost time even when the actions array stays empty.
- A review of a menu can take several observations. Each chooser case retains the recheck count, wait for the destination, all local action times and final outcome. A timeout or ambiguous target never counts as a transfer.
- In `phone.json`, `builds` identifies the binary for each cohort. `timing.rows` and `timing.attempt` define columns for controlled requests and per-step attempts. The emulator target arrays use the same attempt columns. Time fields ending in `Us` are microseconds. The live cases omit personal media digests. The archive records the result of the on-device comparison. Only synthetic PNGs have published file hashes.
- `observed.photoOrderError` compares each visible slide with every saved file. `latePhotoTop` is the later measured y coordinate. Each `samplesSecondsNormalZoom` row gives elapsed seconds, then the three mean channel errors at the normal and zoom positions. This independent check can disagree with the early in-app `restored` observation.
- This archive excludes raw Android logs, phone serial numbers, personal screen content, clipboard payloads, media files and provider links. Gallery names, synthetic test item numbers, build identities and device characteristics are retained to distinguish test configurations.
