# Saturn Release & Signing Guide

## Versioning
`app/build.gradle.kts` reads optional Gradle properties:
- `-PsaturnVersionCode=<int>` (default `1`)
- `-PsaturnVersionName=<semver>` (default `0.1.0`)

Use a git tag (for example `v0.1.0`) to derive both values in CI:
```bash
git tag v0.1.0
git push origin v0.1.0
```

## Signing Release APKs with GitHub Secrets
Do **not** commit a `.jks` keystore to the repository.

1. Generate a release keystore once on a trusted machine:
   ```bash
   keytool -genkeypair -v -keystore saturn-release.jks -alias saturn \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Base64-encode the keystore:
   ```bash
   base64 -w0 saturn-release.jks
   ```
3. Add these GitHub Actions repository secrets:
   - `SATURN_KEYSTORE_B64`
   - `SATURN_KEYSTORE_PASSWORD`
   - `SATURN_KEY_ALIAS`
   - `SATURN_KEY_PASSWORD`
4. In your release workflow step, decode the keystore to a temporary path before running:
   ```bash
   ./gradlew assembleRelease \
     -PsaturnVersionCode="${GITHUB_RUN_NUMBER}" \
     -PsaturnVersionName="${GITHUB_REF_NAME#v}"
   ```
5. Always verify the release build uses your real keystore before distributing publicly (the default `release` block currently falls back to debug signing so CI builds succeed out of the box).
