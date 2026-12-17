
# Setup

Make sure the certificate of every release channel is included in the deep link config: both `android_app` statements of mmm `ur.io/astro/public/.well-known/assetlinks.json` (served at https://ur.io/.well-known/assetlinks.json; `strings.xml` asset_statements points the app at it), and mmm `bringyour.com/.well-known/assetlinks.json`. mmm `ur.io/astro/scripts/assetlinks.test.mjs` lists the signers each file must have; add a new channel there too.

The channels and the keys they ship with (`app/app/build.gradle` signingConfigs):
- Google Play: Play App Signing re-signs with Google's app signing key (Play Console > App integrity), not the `play` upload key.
- GitHub releases and F-Droid (the github flavor, built reproducibly): alias `github` (urnetwork/android#490: this one was missing until 2026-12-17).
- Solana dApp Store: alias `solana_dapp`.
- Ethos dApp Store: alias `ethos_dapp`.

```
# a key's SHA-256, e.g.
keytool -list -v -keystore $BRINGYOUR_HOME/release/android/signing/app.jks  -alias github
# or, with no keystore, the certificate a published APK carries
apksigner verify --print-certs com.bringyour.network-<version>.apk
```

Also make sure developer debug keys are included.

```
keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
```


# Google SSO

Make sure your debug key is added as an Android login.
