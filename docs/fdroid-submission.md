# F-Droid submission draft for WeBack

Everything below is prepared in this repo under `fastlane/metadata/android/`.
The one manual step is filing the merge request on F-Droid's GitLab
(https://gitlab.com/fdroid/fdroiddata/-/merge_requests) with the metadata
file below as `metadata/dev.bots.weback.yml`. A GitLab account is required;
the repo itself needs no changes.

## metadata/dev.bots.weback.yml

```yaml
Categories:
  - Security
  - Development
License: MIT
AuthorName: botsOne
AuthorEmail: bots@botsone.dev
SourceCode: https://github.com/Bots/weback
IssueTracker: https://github.com/Bots/weback/issues
Translation: https://github.com/Bots/weback
Changelog: https://github.com/Bots/weback/releases
Donate: https://botsone.dev

Repo: https://github.com/Bots/weback
RepoType: git
Binaries: https://github.com/Bots/weback/releases/download/v%v/app-release-signed.apk

Builds:
  - versionName: 0.2.4
    versionCode: 4
    commit: v0.2.4
    subdir: app
    gradle:
      - yes

AutoUpdateMode: Version v%v
UpdateCheckMode: Tags
CurrentVersion: 0.2.4
CurrentVersionCode: 4
```

## Notes for the MR

- Buildable from source: pure Gradle (AGP 9.3.2 / Gradle 9.7.1, Kotlin 2.4.10),
  dependencies are androidx/Compose/Shizuku from Maven Central, nothing
  proprietary. Bundled KernelSU modules are GPL-3.0 with pinned SHA-256s.
- No GMS, no Firebase, no telemetry. The app pulls catalog data (JSON only,
  signature-checked) from github.com/Bots/weback-data at runtime; executable
  code is never updated outside the store.
- versionCode scheme is a plain integer (4 = 0.2.4), monotonic, no build
  flavors. `subdir: app` with `gradle: yes` should build `:app` including the
  `:core` and `:framework` project deps.
- Signing: F-Droid signs with its own key, so F-Droid installs cannot update
  over GitHub-release installs (and vice versa). This is expected; mention it
  in the MR description so the F-Droid reviewers see it was considered.
- The fastlane metadata in this repo (title, descriptions, changelog for
  versionCode 4, 512px icon) is what fdroiddata picks up automatically once
  the package is accepted.
- AGP 9.3.2 is very new; if the F-Droid build server's Gradle/SDK versions
  lag, the fallback is pinning the gradle version via the gradle wrapper
  (already committed) — fdroiddata builds use the wrapper by default.

## After acceptance

- Tag every release `vX.Y.Z` as usual; F-Droid's AutoUpdateMode picks tags up
  automatically. No extra release steps.
- Keep `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` updated
  per release (add `5.txt` for v0.2.5, and so on).
