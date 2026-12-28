# Contributing to `page.poli:sdk` (sdk-java)

Thanks for your interest. A few short rules:

## Working method

We use **TDD**: write a failing test first, then the minimum code to
pass. Each public method has a corresponding test in
`src/test/java/`.

## Commit messages

[Conventional Commits](https://www.conventionalcommits.org/):
`feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`.

## Local development

```bash
./mvnw verify                          # compile + format check + unit tests
./mvnw spotless:check                  # format only
./mvnw test                            # unit tests only
./mvnw javadoc:javadoc                 # generate Javadoc into target/site/apidocs/
```

We ship the Maven Wrapper (`./mvnw`) so contributors don't need a
system-wide Maven install. CI fails on any format or test violation.
Every command that runs the tests (`test`, `verify`, `deploy`) needs
`POLI_CONTRACT` set: see below.

Optional: Spotless can auto-format with `./mvnw spotless:apply`.

## API contract tests

`ContractTest` runs every SDK case of the Poli Page API contract
([poli-page/api-contract](https://github.com/poli-page/api-contract)) against
a local mock server, on the blocking and the async facade. CI runs it on every
leg against the contract version pinned in `api-contract.pin`, and
Dependabot proposes each new version. Locally, download that version's
`contract.json` and point `POLI_CONTRACT` at it:

```bash
sha=$(cut -d' ' -f1 api-contract.pin)
curl -fsSL -o /tmp/contract.json "https://raw.githubusercontent.com/poli-page/api-contract/$sha/contract.json"
POLI_CONTRACT=/tmp/contract.json ./mvnw test
```

Without `POLI_CONTRACT` the contract tests fail. Every case must pass: there is
no list of cases allowed to fail.

`CensusTest` runs the census published beside that contract. It fails when a
public method, a param or an error code of the files `surface.map` lists is
missing from the SDK, or is not in the contract. It needs Python 3.9 or later
(`python3`, `python` on Windows; `POLI_PYTHON` names another one) and network
access: it downloads the census from the pinned commit and installs its
grammars in a virtual environment under `target/census/`.

## Reference pages

`scripts/extract-api/` generates the reference pages of the docs site. The
method, param and error code names come from the contract's `contract.json`
(`POLI_CONTRACT`, or else the pinned commit), and so do the API errors of each
method, which are its route's; the signatures and descriptions come from the
Java sources and their Javadoc. Each method's summary, return value and SDK
errors are written in `main.ts`. It fails on a census name it cannot
document, and on a param without Javadoc.

`DocsCoverageTest` runs it, then the contract's `check-consumer.py docs`. It
needs Node 22.18 or later, git, Python and network access. The checker reads
the last release from the git history: a shallow clone needs
`git fetch --unshallow --tags`, which the test runs itself when `CI` is set.

## Documentation snippets

The Java and Kotlin code of `README.md` and of the Install, Quick start,
Authentication, Configuration, Output handling, Render input, Cancellation,
Errors, Observability, and Retries and idempotency pages lives in files of
`examples/`. `ExamplesTest` compiles each `.java` file and runs it against a
mock of the API, and `DocsSnippetsTest` fails on code written inline in those
pages. A new `.java` file needs a row in the table of `ExamplesTest`, with the
requests it sends.

To change a snippet, edit its file. A docs page embeds it with the `Snippet`
component. The README cannot include a file, so it holds a copy under a
`<!-- snippet: <file> -->` marker: paste the new text there too. When the file has `// snippet:start` and
`// snippet:end` lines, only what is between them is shown.

## Integration tests

Integration tests hit the API. They live in a separate Maven profile
and are gated by the `POLI_PAGE_API_KEY` env var:

```bash
export POLI_PAGE_API_KEY=pp_sandbox_...
./mvnw verify -P integration-tests
```

To skip integration tests on push (the default), simply run without
`-P integration-tests` — the profile is not active by default.

## Releasing

How versions are numbered is in [RELEASING.md](RELEASING.md).

Releases are **tag-driven** and publish to Maven Central through the
Sonatype Central Portal ([`release.yml`](.github/workflows/release.yml)).
A tag alone never publishes: the publish job waits for a maintainer to
approve it on the `maven-central-release` environment. Central releases
are immutable — a version can never be deleted or replaced.

1. `main` already carries the version of the next release: change `<version>`
   in `pom.xml`, `internal/Version.java` and `examples/demo/pom.xml` only if
   you release another one. Set the version in every install snippet: the
   `examples/docs/*.gradle.kts` files (see
   [Documentation snippets](#documentation-snippets)), and the Maven and
   Groovy blocks of `README.md` and of the Install page (`install.mdx`).
   `DocsSnippetsTest` fails on one that differs from the newest release in
   `CHANGELOG.md`.
2. Move `[Unreleased]` to `[X.Y.Z] - YYYY-MM-DD` in `CHANGELOG.md`.
3. If the release breaks callers (a major, or a minor while on `0.x`), add
   a section to `MIGRATION.md`.
4. Merge `chore(release): vX.Y.Z` to `main` and wait for CI to go green.
   Check that the pinned API contract has the release's major.minor, and
   that no public symbol of the last release is gone without a major bump:
   `./scripts/check-contract-version.sh X.Y.Z`.
5. Optional local dry run (needs the release GPG key): build the signed
   bundle without uploading anything, with `contract.json` downloaded as in
   [API contract tests](#api-contract-tests):
   ```bash
   POLI_CONTRACT=/tmp/contract.json ./mvnw -B -P release -Dcentral.skipUpload=true deploy
   ```
   The bundle is written to `target/central-publishing/central-bundle.zip`.
   Add `-Djapicmp.skip=true` only if nothing is on Central yet.
6. Tag the merge commit and push the tag:
   `git tag vX.Y.Z <sha> && git push origin vX.Y.Z`.
7. The `verify` job checks that the tag matches `pom.xml`, that its
   major.minor is the pinned API contract's and that it removes no public
   symbol without a major bump, then runs the full build and
   the unsigned release-profile build (sources + javadoc JARs, japicmp
   against the previous release on Central). japicmp refuses any
   incompatible change, major bump or not: see
   [RELEASING.md](RELEASING.md#versions).
8. Approve the `publish` job in the Actions UI. It signs, uploads to the
   Central Portal, auto-publishes, waits until the deployment is
   PUBLISHED, then creates the GitHub Release from the `CHANGELOG.md`
   section.
9. Check `https://repo1.maven.org/maven2/page/poli/sdk/X.Y.Z/` (Central
   sync can take 10–30 minutes after PUBLISHED).
10. Before the next change that the changelog lists, set `pom.xml`,
    `internal/Version.java` and `examples/demo/pom.xml` to the next version
    (see [RELEASING.md](RELEASING.md#versions)): its major.minor stays the
    pinned API contract's. `VersionTest` fails on another one, and on an
    `[Unreleased]` entry under a released version.

The Central user token and the GPG key live as environment secrets on
`maven-central-release` (`CENTRAL_USERNAME`, `CENTRAL_PASSWORD`,
`GPG_PRIVATE_KEY`, `GPG_PASSPHRASE`). The signing key is
`2DBB20D4D79D527DE02B8C3635C61308FA37BB15`, published on
keys.openpgp.org.

### Stable vs. prerelease channels

Maven Central treats any semver with a non-numeric suffix as a
prerelease (`1.0.0-RC1`, `2.0.0-beta1`). Build tools resolve only
stable versions by default; users opt in with explicit version pins.

#### Cutting a prerelease

1. Bump `<version>` to e.g. `2.0.0-RC1`. Maven's convention is
   uppercase suffix without a dot (`RC1`, not `rc.1`) — keep this for
   compatibility with `versions-maven-plugin`.
2. Move `[Unreleased]` → `[2.0.0-RC1] - YYYY-MM-DD` in `CHANGELOG.md`.
3. Commit `chore(release): v2.0.0-RC1`.
4. Tag `v2.0.0-RC1` and approve the publish job, as above. The workflow
   marks the GitHub Release as a prerelease.

Users opt in:

```xml
<dependency>
    <groupId>page.poli</groupId>
    <artifactId>sdk</artifactId>
    <version>2.0.0-RC1</version>
</dependency>
```

#### Promoting a prerelease to stable

When the prerelease is ready, cut a stable release at the same semver
minus the suffix:

1. Bump `<version>` to `2.0.0` (drop the suffix).
2. Move the prerelease entries in `CHANGELOG.md` under
   `[2.0.0] - YYYY-MM-DD`.
3. Merge, tag `v2.0.0`, approve the publish job.

Stable and prerelease versions must never share a tag — once a
prerelease is promoted, the next prerelease starts a new pre-suffix
sequence (e.g. `2.1.0-beta1`).
