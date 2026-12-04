# Contributing to Antigravity for Android

Thank you for helping improve **Antigravity for Android**! To keep `main` stable and safe for every user, please follow these guidelines.

## Workflow

1. **Fork** [`Apel100/Antigravity`](https://github.com/Apel100/Antigravity) and create a feature branch from `main` (e.g., `feat/my-improvement` or `fix/issue-123`).
2. **Keep changes focused**: Avoid unrelated formatting churn or modifying CI signing/keystore configs.
3. **Maintain localization parity**:
   - Ensure every string key added or changed in `app/src/main/res/values/strings.xml` is mirrored 1:1 in `app/src/main/res/values-id/strings.xml` (and `values-pt/strings.xml` where applicable).
4. **Never commit secrets or local environment files**:
   - Do not commit `local.properties`, `.jks`/`.keystore` files, OAuth tokens, or GitHub PATs.
5. **Verify before opening a PR**:
   - Run `./gradlew assembleDebug` (or verify against the CI workflow `.github/workflows/android-release.yml`).
6. **Open a Pull Request** targeting `main` using the PR template. Direct pushes and force-pushes to `main` are disabled; PRs require passing CI checks and review before merging.

## Code Conventions

- Follow standard Kotlin official style (`kotlin.code.style=official`).
- Keep UI components clean in Jetpack Compose Material 3 using centralized theme/semantic tokens rather than hardcoded colors.
- Keep package/application ID (`id.vern.antigravity`) unchanged so existing installs and glibc binary/path patching (`BootstrapInstaller`) continue to work seamlessly.

## License

By contributing, you agree that your contributions will be licensed under the **GNU Affero General Public License v3.0 ([AGPL-3.0](LICENSE))**.
