# ZKVC/Hopeland handheld scanner support

This fork adds physical barcode, UHF RFID and HF RFID (ISO14443A) scanning to Grocy's
existing product-barcode screens for ZKVC ZKV830 (and the SDK's HY820/HY830 family).
Camera, Honeywell, and generic keyboard-wedge scanners remain available. The visible
scanner-mode selector cycles **Barcode → UHF RFID → HF RFID**; an optional **Enable HF
RFID** setting in **Settings → Scanner → ZKV830 HF RFID** (also available in the selector)
can disable HF for devices without an HF reader, so the left button then cycles only
Barcode/UHF. HF is disabled by default because it is optional on the ZKV830. The setting is
persisted; disabling it closes the HF reader and returns an active HF session to Barcode.
The left button switches
mode and the right button or trigger scans. UHF is continuous until the right/trigger is
released or pressed again. If the vendor scanner cannot be opened, the app continues
without the hardware scanner.

The SDK's binary HY830 `KeyManager` maps `com.eastaeon.rfidkey` to `KEY_TRIG` (12) and
`com.eastaeon.scankey` to `KEY_SCAN` (11). This was verified by reading `Adapt`/`KerHandler`
and the binary receiver, not inferred from the button names. F9/Break are also retained
as the SDK's Android trigger fallback for HY820/HY830.

## Source and binary provenance

The vendor binaries are copied unchanged from **Android Handheld SDK v3.45 (English)**, downloaded from
https://archive.org/details/android-handheld-sdk-v-3.45-english. Archive metadata identifies the SDK as
"ZKVC ZKV830 SDK". The source ZIP is 29,224,258 bytes and has MD5
`29349ae14a41ee2ced384695c6fd5082`. The relevant reference implementations are
`Example/PDAExample/app/src/main/java/com/hopeland/pda/example/scanner/ScannerActivity.java`,
`hf/ReadISO14443Activity.java`, `uhf/ReadEPCActivity.java`, and `uhf/UHFBaseActivity.java`.
Both RFID readers use the `OutPutEPC` callback; the SDK example uses `model._EPC` for the
HF UID as well as UHF EPC.

Vendor binaries and SHA-256 checksums are recorded in `app/libs/zkvc/SHA256SUMS` and
`app/src/main/jniLibs/SHA256SUMS`. The vendor supplies the redistribution rights; retain
its notices and the source archive URL when redistributing. No additional runtime
permission is required beyond those already used by the app.

## Implementation notes

- `ZkvcScannerUtil` opens/closes the scanner with the existing fragment lifecycle.
- `MainActivity` forwards trigger keys to the current `BaseFragment`; `Adapt` registers
  the vendor's own key receiver and provides distinct left/right/trigger callbacks. The
  HY830 `rfidkey` trigger calls `decode()` just like the scan key; the left key changes
  mode. Scanner deactivation restores `enableBlockScankey(true)` before closing.
- A visible mode button and short vibration confirm every mode change. A tap on the button
  opens the same mode selector; RFID and barcode results show the source and value and then
  use the existing per-page barcode callback.
- UHF/HF are closed when leaving a page and the single-thread executor is shut down on
  fragment destruction; UHF starts with the vendor's `GetEPC(1, 1)` inventory and stops
  when the trigger is released. The HY830 vendor has no `close()` API; `Adapt.init()` owns
  its receiver registration, which the app tracks and unregisters on exit without adding
  a duplicate registration. A failed inventory is stopped and closed. Key-handler removal checks
  ownership so a late fragment stop does not clear the next fragment's handler.
- One single-thread executor prevents overlapping three-second blocking `decode()` calls.
- Barcode bytes are decoded as UTF-8, falling back to GBK as in the SDK example.
- The right/trigger keydown calls `startScan()` when the vendor implementation exposes it,
  then calls `decode()`; keyup calls `stopScan()`. The SDK's public interface has no
  `scan_start`/`scan_stop`; those names are concrete implementation methods. The SDK's `decode()` also starts/stops
  scanning internally. Logs contain scanner class and lifecycle, not barcode contents.
- The vendor SDK contains `arm64-v8a` and `armeabi-v7a` native libraries; unsupported
  architectures and devices without vendor JNI libraries are handled gracefully.
- The vendor AAR declares Android 26; the app retains its Android 23 minimum by overriding
  only the library manifest check because the vendor SDK is opened only on handhelds.
- Device-in-the-loop verification is still required for the three physical buttons, UHF
continuous read/release, HF14443A cards, barcode output, and SDK compatibility with the
exact ZKV830 firmware. The APK's success in a local build does not prove hardware behavior.

## Build

```sh
./gradlew testDebugUnitTest assembleDebug
```

The release build is unsigned unless the builder supplies a signing configuration. The
Release artifact must therefore be described as an unsigned release APK; Android's
package installer may require a signed build for direct installation.
