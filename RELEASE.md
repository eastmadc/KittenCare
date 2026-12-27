# KittenCare releases

[Build](.github/workflows/build.yml) runs the Gradle checks on Java 25 for pull requests, pushes to `main` and `v*` tags. It saves the JAR and `SHA256SUMS` as the `kittencare` workflow artifact. The JAR targets Java 21. Check both ends of the supported range on the required server JVM before publishing. Release candidates such as `1.1.0-rc.2` stop there. All publication switches default to off.

## Prepare 1.1.0

1. Finish the [Paper checks](TESTING.md) and review the exact release build. Set the Gradle version to `1.1.0`, add the approved notes under `## 1.1.0` in [CHANGELOG.md](CHANGELOG.md) and verify the name and author in the packaged `plugin.yml`.
2. In `eastmadc/KittenCare`, apply an active [tag ruleset](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-rulesets/creating-rulesets-for-a-repository) to `v1.1.0`. Restrict creation to trusted maintainers and prevent changes and deletion. Review the tagged workflow before granting it access to upload tokens.
3. Prepare each destination separately. Confirm its owner, project identifier and support for every version listed in the workflow before enabling it. Use Actions **variables** for the settings below. Store credentials only as Actions **secrets**.

| Destination | Repository variables | Secret |
| --- | --- | --- |
| GitHub | `RELEASE_ENABLED=true` | The release job uses GitHub's temporary token. |
| [Hangar](https://hangar.papermc.io/api-docs) | `HANGAR_ENABLED=true` and `HANGAR_PROJECT_SLUG` from the approved KittenCare project owned by eastmadc | `HANGAR_API_TOKEN` scoped to the project with View Public Info and Create Version access |
| [CurseForge](https://support.curseforge.com/support/solutions/articles/9000197321-curseforge-api) | `CURSEFORGE_ENABLED=true`, numeric `CURSEFORGE_PROJECT_ID` from the KittenCare dashboard and `CURSEFORGE_GAME_VERSIONS=1.21.8,1.21.9,1.21.10,1.21.11,26.1.1,26.1.2,26.2,26.3,26.4,26.4.1` | `CURSEFORGE_TOKEN` for the uploading author |

Keep CurseForge disabled for 1.1.0. The workflow handles files and release notes. Create and review project pages separately. Check the CurseForge project ID carefully. The upload API addresses the destination by number. Keep a destination disabled if its version label is unavailable.

After the exact JAR passes the server checks and review, record its SHA-256 in the `v1.1.0` check in [build.yml](.github/workflows/build.yml). Update its comment to describe the tested JAR. Review that change before merging.

Compare the JAR from the hosted `main` build with the reviewed file before tagging. For `v1.1.0`, the packaging step also checks the JAR against the reviewed SHA-256 in the workflow. A mismatch stops the build before publication. If the hosted file differs, investigate the source, JDK, dependencies and archive contents. Repeat the server checks and review on the exact file before changing the pin.

## Publish and verify

Only the first run for a newly pushed, protected `v1.1.0` tag can publish. The workflow checks that the tag still resolves to the build commit before [creating the GitHub release](https://cli.github.com/manual/gh_release_create) with `KittenCare-1.1.0.jar` and `SHA256SUMS`. Each opted-in service then receives the same checked build artifact and notes. Neither service depends on the other.

Download the GitHub release assets, run `sha256sum -c SHA256SUMS` and compare the digest with the tested JAR. Verify each destination's owner, version, notes and file, including any pending moderation. Disable the publishing switches afterwards.

If a download fails during the tag build, rerun it to verify the same commit. Confirm the tests, packaging and pinned checksum pass. If no release exists, a maintainer can approve a manual release using the reviewed JAR and checksum from the successful `main` build of that exact commit. Check the protected tag still points there and compare the JAR to the pinned SHA-256. Use the tagged changelog. Stop if a test fails, a digest differs or any check is missing.

Re-running a workflow does not publish. If an upload fails or times out, first inspect the destination for a partial release, draft or pending file. Complete only missing uploads from the verified artifact after review. Keep the original tag and checksum.
