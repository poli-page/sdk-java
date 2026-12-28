# Releasing

## Versions

`page.poli:sdk` shares its major.minor with the Poli Page API: SDK `0.19.x`
talks to API `0.19`, passes the [API contract](https://github.com/poli-page/api-contract)
`v0.19.0`, and is released once the API runs that version. Patch numbers are
free: a fix to the SDK alone is a patch, whatever the API's patch. A change
of the API contract, a new SDK feature and a raise of the minimum Java version
are each a minor. The SDK may skip minors when it has nothing to ship for
one. The Release workflow refuses a tag whose major.minor differs from the
contract version pinned in `.github/workflows/`; run
`./scripts/check-contract-version.sh X.Y.Z` to check before tagging.

`main` carries the version of the next release, in `pom.xml` and
`internal/Version.java`, so that a build of any commit installs under it.
Its major.minor is always the one of the contract in `api-contract.pin`: a PR
that pins a new contract minor also sets the version in `pom.xml`,
`internal/Version.java`, `examples/demo/pom.xml` and the `[Unreleased]` entry
of `CHANGELOG.md`. `VersionTest` fails otherwise.

A release that removes a public symbol of the last one needs a major bump (a
minor bump while on `0.x`): the version check above refuses it otherwise. The
release profile's japicmp still refuses any incompatible change, even with that
bump: adapt its configuration in `pom.xml` before tagging such a release.

## Steps

The release steps, from the version bump to the Maven Central approval, are
in [CONTRIBUTING.md](CONTRIBUTING.md#releasing).
