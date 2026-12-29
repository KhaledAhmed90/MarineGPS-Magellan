# Android release reproducibility

The build workflow assembles and tests the release, then runs a clean second build with the Gradle build cache disabled and tasks forced to run again. Compare these files from the same commit and runner. A different version or source revision should normally change the hash.

- Check the commit and SHA-256 in `build-provenance.txt` against the extracted APK.
- Require identical SHA-256 values and a final `MATCH` in `reproducibility.txt`. The two APKs are also compared byte for byte.
- Require an empty `apk-diff.txt` and inspect the ZIP order and signing block hashes in `apk-metadata-diff.txt`.
- Check successful v2 signature verification, a single signer, and certificate SHA-256 `8280d01969ce8128fdb5940eea83010ec69385e9fdb6dc6ecfdeed07974106c9`.
- Check the expected application ID, release version, icon and non-debuggable manifest, INTERNET and ACCESS_NETWORK_STATE for optional forecasts, cleartext disabled and zero failures, errors or skipped tests in all release XML reports.

## Preview updates

The `feature/offline-coastal-forecast` branch in `KhaledAhmed90/MarineGPS-Magellan` publishes a standalone `MarineGPS-preview.apk` after the tests pass. It updates local previews 7 and 8 in place. Keep the application ID `com.marinegps.app.preview` and increment `versionCode` for each new preview. A build signed with an earlier disposable CI key cannot be updated with this certificate.

- Build with `-PunsignedPreview=true` on the test runner. The short-lived `signing-input` artifact is unsigned. Only install the final APK.
- The signing job runs on a separate runner without checkout or Gradle. Keep the `marinegps-preview` environment restricted to the exact branch above. Its only secret, `MARINE_PREVIEW_KEYSTORE_BASE64`, holds the base64-encoded local preview keystore. Never commit the keystore or use the production key for previews.
- The job checks the debug package and requires one signer with SHA-256 certificate fingerprint `f820f5e7c127c471f556f46e81b4c7fb52c8865af89f61a26d8058aeecc1b8bd`. Missing or mismatched signing material prevents publication. For a compatible local build, set `MARINE_KEYSTORE_PATH` to the original preview keystore and run `:app:assembleDebug` without the unsigned flag.

Other feature branches and forks keep disposable debug signatures. Release signing and reproducibility checks run separately.

Starting with preview 10, a separate job publishes the verified APK as a GitHub prerelease for each new version code. It has no checkout or signing key. Keep the tag `preview-<versionCode>`, title `Marine GPS Preview <N>` (from `-devN-preview`), and asset `MarineGPS-preview.apk` in sync with the in-app checker. Do not replace an existing build. Increment both numbers to publish an update. The checker reads the ten most recent releases and ignores drafts, stable releases and older codes.

To check the update path on a phone, install a previous updater-enabled preview, open it online, and choose Update now. Check the Android prompt, then verify the new code and the existing waypoints and catch log. Repeat the launch offline. The app must remain usable without an update prompt for an unavailable download.

## Evidence

RC2 run 46067353553 showed identical decompressed entries but different signing blocks. The build now sets `dependenciesInfo.includeInApk = false` without changing the signing key. RC5 run 49659994914 and RC6 run 51547134466 each produced identical release APKs across both builds. RC6 APK SHA-256 was `c5e3b8c345f9b181ca431f2806ffec07e024adc84d697cf5fc9810ac38495015`.

The comparison checks repeatability on one runner. The Java patch version and runner image can change. Independent builds on other machines are not covered.
