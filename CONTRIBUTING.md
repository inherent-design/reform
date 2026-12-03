# Contributing

Use [README](README.md) for prerequisites and [development](docs/development/README.md) for build and ownership details. Public 0.4.2 is the released baseline; development 0.5 additions retain their documented availability and limits. Discuss a change that alters serialized meaning, authority, supported platforms or licensing before depending on it.

Code contributions use Apache-2.0; preserve applicable copyright and third-party notices. Published 0.1.0 retains its original MIT terms.

Implement against the pinned artifacts. Keep common/core signatures free of client and optional-mod types. Introduce public extension contracts through independently compiled consumers; do not require private implementation access. Preserve existing source formats, defaults, saved values, and native callbacks when changing bindings.

Before a commit:

1. Run `mise run format` for changed Java/Markdown.
2. Run `mise run check` and relevant native checks for affected claims.
3. Review the diff, generated metadata and distribution contents.
4. Update the owning documentation and verification limits.

Never commit game runs, secrets, downloaded dependency binaries or decompiled sources. The checksum-verified Gradle wrapper JAR is intentionally tracked. Use conventional commit subjects with proportional detail.

Use `type(scope): summary`, for example `fix(editor): retain the draft after navigation`. The supported types are `feat`, `fix`, `perf`, `refactor`, `docs`, `build`, `ci`, `test`, `style`, `chore`, and `revert`. Mark incompatible changes with `!` or a `BREAKING CHANGE:` footer. CI checks new commits after the latest stable tag with pinned git-cliff; historical commits and published changelog sections remain unchanged. Release preparation uses `chore(release): ...`, which git-cliff excludes from user-facing notes. Follow the [publishing procedure](docs/publishing.md#ci-and-release-procedure) to generate entries instead of composing a second changelog by hand.

Reports should identify the tested version, physical side, relevant settings, reproduction and expected/observed behavior. Report sensitive vulnerabilities through [private reporting](SECURITY.md).
