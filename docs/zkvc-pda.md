# ZKVC/Hopeland handheld scanner support

This fork adds physical-trigger barcode scanning to Grocy's existing product-barcode
screens for ZKVC ZKV830 (and the SDK's HY820/HY830 device family). Camera, Honeywell,
and generic keyboard-wedge scanners remain available. The SDK uses **F9** for HY820
and **Break** for HY830/ZKV830. If the vendor scanner cannot be opened, the app
continues without the hardware scanner.

## Source and binary provenance

The vendor binaries are copied unchanged from **Android Handheld SDK v3.45 (English)**, downloaded from
https://archive.org/details/android-handheld-sdk-v-3.45-english. Archive metadata identifies the SDK as
"ZKVC ZKV830 SDK". The source ZIP is 29,224,258 bytes and has MD5
`29349ae14a41ee2ced384695c6fd5082`. The relevant reference implementation is
`Example/PDAExample/app/src/main/java/com/hopeland/pda/example/scanner/ScannerActivity.java`.

Vendor binaries and SHA-256 checksums are recorded in `app/libs/zkvc/SHA256SUMS` and
`app/src/main/jniLibs/SHA256SUMS`. The vendor supplies the redistribution rights; retain
its notices and the source archive URL when redistributing. No additional runtime
permission is required beyond those already used by the app.

## Implementation notes

- `ZkvcScannerUtil` opens/closes the scanner with the existing fragment lifecycle.
- `MainActivity` already forwards trigger keys to the current `BaseFragment`; no new
  receiver or exported component is required.
- One single-thread executor prevents overlapping three-second blocking `decode()` calls.
- Barcode bytes are decoded as UTF-8, falling back to GBK as in the SDK example.
- The vendor SDK contains `arm64-v8a` and `armeabi-v7a` native libraries; unsupported
  architectures and devices without vendor JNI libraries are handled gracefully.
- The vendor AAR declares Android 26; the app retains its Android 23 minimum by overriding
  only the library manifest check because the vendor SDK is opened only on handhelds.
- Device-in-the-loop verification is still required for physical trigger behavior and
  SDK compatibility with the exact ZKV830 firmware. The APK's success in a local build
  does not prove hardware behavior.

## Build

```sh
./gradlew testDebugUnitTest assembleDebug
```

The release build is unsigned unless the builder supplies a signing configuration. The
Release artifact must therefore be described as an unsigned release APK; Android's
package installer may require a signed build for direct installation.
