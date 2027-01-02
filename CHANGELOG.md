# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Removed

- **Breaking:** `ThumbnailOptions.idempotencyKey()`, the builder's
  `idempotencyKey(...)` and the constructor's last argument; the constructor is
  now `(shortSide, width, format, quality, pages)`. In the API
  contract only the render methods take an idempotency key.
  `documents().thumbnails` still sends a generated `Idempotency-Key`, the same
  on every retry of a call. See [MIGRATION.md](MIGRATION.md).

### Added

- `ThumbnailOptions.shortSide()` and the builder's `shortSide(...)`: the short
  side of each page in pixels, whatever its orientation. `width` is its
  deprecated name; the API refuses both together. `shortSide` is the first
  argument of the constructor.
- `DocumentDescriptor.diagnostics()`: what a render did without failing (a
  clipped element, a missing asset, a dropped font), as a list of
  `Diagnostic` (`kind`, `message`, and `elementId` or `path`) on the
  descriptor of `render().document(...)`. It is empty when the API reports
  nothing and `null` when the API does not send the field, as on
  `documents().get(id)`. `kind` is an open set: an unknown value is returned
  unchanged. The descriptor's previous constructors keep working, with a
  `null` `diagnostics`.
- `DocumentDescriptor.deleteAfter()` (an `Optional<Instant>`, empty for a
  permanent document) and `DocumentDescriptor.storage()` (`"ephemeral"`,
  `"permanent"`, or any other value the API sends, unchanged), on the
  descriptor of `render().document(...)` and `documents().get(id)`. Both are
  empty / `null` when the API does not send them. The SDK never compares
  `deleteAfter` with its own clock: a deleted document is the API's `410
  DOCUMENT_GONE`. An ephemeral document is deleted at `deleteAfter`: download
  the PDF right after the render when you need it. The descriptor's previous
  constructors keep working, with an empty `deleteAfter` and a `null`
  `storage`.
- `client.auth().whoami()` (and `client.authAsync().whoami()`): the identity of
  the API key, from `GET /v1/me`: how it authenticates (`IdentityAuth`), the
  key (`IdentityKey`) and its organization (`IdentityOrg`), as an `Identity`.
  The API's `user` field is not returned.
- `client.render().preview(input)` (and `client.renderAsync().preview(input)`):
  render the HTML preview of an input and its page count, from `POST
  /v1/preview`, without storing a document. It returns the same
  `DocumentPreviewResult` as `documents().preview(id)`.
- `PoliPageErrorCode.ACCOUNT_DELETION_SCHEDULED`,
  `ORGANIZATION_DELETION_SCHEDULED`, `ENVIRONMENT_NOT_FOUND`, `STORAGE_ERROR`
  and `TEMPLATE_HTML_MISSING`: five codes the API already returns, now with a
  constant. `ex.code()` is unchanged.
- `PoliPageErrorCode.UNSUPPORTED_FEATURE` (HTTP 422): the document uses
  something the renderer does not support, named in the message. It is thrown
  as a `PoliPageValidationException` and is not retried.

### Changed

- CI, the integration tests and the Release workflow run the API contract
  v0.33.0-dev.3. It adds a case and demo page fields for integration
  libraries, and checks of their demo app; the SDK does not change.
- CI, the integration tests and the Release workflow run the API contract
  v0.33.0-dev.2. It adds the diagnostic kinds `ignored-attribute` and
  `ignored-style`, which `diagnostics()` returns unchanged. No method, param or
  error code changes.
- CI, the integration tests and the Release workflow run the API contract
  v0.32.0 (format 6). It adds the diagnostic kind `missing-character`,
  which `diagnostics()` returns unchanged, and cases that check the request
  headers and a client built with no retry or timeout options. The SDK passes
  it with no change to how it calls the API.
- CI, the integration tests and the Release workflow run the API contract
  v0.31.0. The contract adds the code `UNSUPPORTED_FEATURE`, on a render, a
  preview and `documents().thumbnails`.
- `main` carries the version of the next release, 0.33.0: `./mvnw install` at a
  commit puts `page.poli:sdk:0.33.0` in your local Maven repository, and the
  `User-Agent` header names that version.
- `scripts/check-contract-version.sh`, which the Release workflow runs, also
  refuses a release that removes a public symbol of the last one without a
  major bump (a minor bump while on `0.x`).
- The reference pages take their method, param and error code names from the
  API contract's census. `render().preview` and `auth().whoami` get a page and
  an example, and the errors page lists every code of the contract.
- `./mvnw test` also checks the docs coverage (`DocsCoverageTest`), which
  needs Node 22.18 or later and git.
- `./mvnw test` also runs the API contract's census (`surface.map`,
  `CensusTest`), which needs Python 3.9 or later.
- CI, the integration tests and the Release workflow run the API contract
  v0.29.0. Since v0.29.0-dev.7 it only drops the case where
  `documents().thumbnails` gets `429 OVERAGE_CAP_EXCEEDED`; the SDK passes it
  with no change to its code.
- CI, the integration tests and the Release workflow run the API contract
  v0.29.0-dev.7 (format 4). It adds generated error cases and cases that send
  every param of each method; the SDK passes them with no change to its code.
- The contract tests require every case to pass: `contract-skip.json` is gone,
  and `./mvnw test` without `POLI_CONTRACT` now fails instead of skipping them.
- CI, the integration tests and the Release workflow run the API contract
  v0.26.0-dev.1, whose document descriptor carries `deleteAfter` and
  `storage`.
- CI, the integration tests and the Release workflow run the API contract
  v0.25.0. The contract adds SDK cases for `GET /v1/me` (`auth.whoami`) and
  `POST /v1/preview` (`render.preview`), with the normalization `N-IDENTITY`,
  and no new error code. The SDK passes all of them.
- CI, the integration tests and the Release workflow run the API contract
  v0.24.0. The contract adds `POST /v1/preview`, `POST /v1/projects/:project/uploads`
  and a changed `POST /v1/projects/:project/publish`, with the codes
  `PROJECT_TOO_LARGE`, `UPLOAD_NOT_FOUND`, `UPLOAD_CHECKSUM_MISMATCH` and
  `UPLOAD_FILE_MISSING`. The SDK does not call these routes, so it adds no
  method and no error code for them; every case of the contract passes
  unchanged.

### Fixed

- The docs and comments say that `sandbox` documents expire at most 7 days after
  creation, not 30 days.
- Reference docs: each method page lists the error codes the API contract gives its
  route, plus those the SDK raises itself.
- An async call that fails or is cancelled fires `onError` before its future
  completes, so code that reads what `onError` recorded right after `join()`
  (or in `whenComplete`) sees the error. `onError` still fires once per call:
  a `cancel` that arrives while a failure's `onError` runs loses to that
  failure (it returns `false`, and the future completes with the failure).

## [0.19.0] - 2026-12-05

### Added

- Document integrity proof. `DocumentDescriptor.sha256()` (`null` when the API
  has no hash or does not send it; the constructor without it stays, with
  `sha256` `null`), `documents().proof(id)` returning
  `DocumentProofResult` (the proof and its compact JWS; the SDK does not verify
  the signature), and `documents().verify(sha256)` returning `VerifyResult`.
  New records: `DocumentProofResult`, `DocumentProof`, `DocumentProofDocument`,
  `DocumentProofHashes`, `VerifyResult`, `IntegrityMatch`. `DocumentsAsync` has
  the same methods.
- `documents().verifyBytes(bytes)` and `documents().verifyFile(path)` hash
  locally with SHA-256 (the file is read as a stream, never uploaded), then
  call `verify`. A file that cannot be read, or is not a regular file, fails
  with `io_error` (`Failed to read file: <path>: <reason>`) before any request.
- `PoliPageErrorCode.PROOF_NOT_AVAILABLE` (HTTP 404, not retried) and
  `PoliPageErrorCode.PROOF_SIGNING_UNAVAILABLE` (HTTP 503, retried like any
  5xx).

### Changed

- CI, the integration tests and the Release workflow run the API contract
  v0.19.0.

## [0.18.0] - 2026-12-04

### Added

- `PoliPageErrorCode.PROJECT_ROLE_REQUIRED` (HTTP 403, your role on this
  restricted project is too low; the body names `requiredRole`) and
  `PoliPageErrorCode.PROJECT_ACCESS_REQUIRES_PRO` (HTTP 403, project-level
  access needs the Pro plan or above), raised as `PoliPageAuthException`.
  Neither is retried.

### Changed

- CI, the integration tests and the Release workflow run the API contract
  v0.18.0.

## [0.17.0] - 2026-12-01

### Added

- `PoliPageErrorCode.API_KEY_EXPIRED` (HTTP 401, the key's expiry has passed)
  and `PoliPageErrorCode.PROJECT_OUT_OF_SCOPE` (HTTP 403, the key is
  restricted to other projects than the one rendered), raised as
  `PoliPageAuthException`. Neither is retried.

### Changed

- CI, the integration tests and the Release workflow run the API contract
  v0.17.0.

## [0.15.0] - 2026-11-17

Conformance with the Poli Page API contract v0.15.0
([poli-page/api-contract](https://github.com/poli-page/api-contract)). The
SDK shares its major.minor with the Poli Page API, so it moves from 0.13 to
0.15 (see [RELEASING.md](RELEASING.md#versions)). No public API change:
upgrading needs no code change.

### Changed

- CI, the integration tests and the Release workflow run the API contract
  v0.15.0 (format 2): the harness fails a call that returns sooner than the
  case's `expect.minCallMs`, timed on a monotonic clock, which the
  `timeout.hang` and `download.timeout` cases now use instead of a
  per-request `minGapMsBefore`. The contract adds the retry rule
  R-WAIT-FULL: no wait ends early (see the attempt timeout fix below).
- The `User-Agent` carries `poli-page-sdk-java/0.15.0`.

### Fixed

- The attempt timeout never fires early. API requests also carried the JDK's
  request timeout, a timer that truncates the time left to whole milliseconds
  (and reads the wall clock up to JDK 25), so it can fire up to a millisecond
  before the bound. Only the SDK's own monotonic timer bounds an attempt now, as it
  already did the download.
- Docs: the `PoliPageValidationException` Javadoc names `TEMPLATE_UNSAFE`
  (400, not retried) among the validation codes.

## [0.13.0] - 2026-11-02

Conformance with the Poli Page API contract v0.13.0
([poli-page/api-contract](https://github.com/poli-page/api-contract)). From
this release the SDK shares its major.minor with the Poli Page API: SDK
`0.13.x` goes with API `0.13`, so there is no Java `0.12.x`. See
[RELEASING.md](RELEASING.md#versions) and
[MIGRATION.md](MIGRATION.md#from-0110-to-0130).

### Changed

- **BREAKING**: A 2xx API answer whose body is not JSON (an HTML page from a
  proxy or a captive portal, an empty body, or JSON followed by anything
  else) is `invalid_response` with the message `Invalid response: HTTP
  <status> body is not JSON` (was `Failed to parse <path> response as
  <Type>`). It keeps the real 2xx as `statusCode()` and the answer's
  `x-request-id` as `requestId()`, and is never retried. JSON followed by
  other text used to be accepted. JSON of the wrong shape is still
  `invalid_response`, with the old message naming the expected type; so is
  a body that is just `null`, which used to return `null` from
  `documents().get` and `render().document` and throw a
  `NullPointerException` from `documents().thumbnails`.
- **BREAKING**: `toPayload()` answers `status` `502` for `invalid_response`
  (it answered the 2xx). The error's own `statusCode()` keeps the 2xx.
- **BREAKING**: A presigned-URL download that passes `requestTimeout` fails
  with `DOWNLOAD_FAILED` and the message `Failed to download PDF: timeout`
  (was `Failed to download PDF: network error`). It still has no status and
  is never retried. Only a timeout that fired gives this message; a dropped
  connection, or a body shorter than its `Content-Length`, stays `network
  error`.
- **BREAKING**: `render().pdfStream()`, `renderAsync().pdfStream()`,
  `renderToFile` and `renderToFileAsync` now bound the download's body with
  `requestTimeout` as an idle timeout: each read that waits longer than
  `requestTimeout` for the next bytes fails with `DOWNLOAD_FAILED`
  (`Failed to download PDF: timeout`). A stalled storage connection used to
  block `read()` until it closed. The time the caller spends between two
  reads does not count, so a large PDF read slowly is not cut off.
  `render().pdf()` and `downloadPdf()` keep bounding the whole download.
- **BREAKING**: An `io_error` from `renderToFile` / `renderToFileAsync` has
  the message `Failed to write PDF: <reason>` (was `Failed to write PDF to
  <path>: <ExceptionClass>`). The reason always names the target, then the
  cause: the OS reason for a file-system error, e.g. `Failed to write PDF:
  /out/invoice.pdf: Permission denied`, or the JDK exception's message for
  any other I/O error, e.g. `Failed to write PDF: /out/invoice.pdf: No space
  left on device`. The JDK exception is still `getCause()`, and the target
  file is still left as it was.
- **BREAKING**: `renderToFile` / `renderToFileAsync` check the target
  before any request, so a file that cannot be written no longer costs a
  render. They fail with `io_error`, leaving everything as it is, when the
  target exists and is not a regular file (a directory, a FIFO, a device or
  a socket: `Failed to write PDF: /out/invoice.pdf: not a regular file`) or
  is not writable, or when its directory is not a directory, cannot be
  created or is not writable (e.g. `Failed to write PDF: /out/invoice.pdf:
  Permission denied`). A read-only file used to be replaced, since moving a
  file into place needs only the directory's permission, and so did an
  empty directory, a FIFO or a socket; a missing directory failed only
  after the render. The check reads attributes only and never opens the
  target.
- `renderToFile` / `renderToFileAsync` create missing parent directories
  (a missing directory used to be an `io_error`).
- `renderToFile` / `renderToFileAsync` follow a symbolic link: the file it
  points to is replaced and the link stays a link (the link itself used to
  be replaced by a regular file). An existing target keeps its POSIX
  permissions (it used to get the defaults of a new file). Its owner and
  any other hard link to it are not kept: the file is replaced, not
  rewritten.

### Added

- `PoliPageErrorCode.INVALID_RESPONSE` (`"invalid_response"`) and
  `PoliPageErrorCode.IO_ERROR` (`"io_error"`). `isRetryable()` is `false`
  for both.
- `ErrorPayload` is documented as the integrations' error body: a JSON
  mapper writes exactly `code`, `message`, `status` and `requestId`, nulls
  included. The contract tests check these keys and the statuses for
  `network_error`, `timeout` and `invalid_response` against the contract.
- Releases check the API contract version: the Release workflow fails when
  the tag's major.minor differs from the API contract version the
  workflows pin. `scripts/check-contract-version.sh X.Y.Z` runs the same
  check by hand. [RELEASING.md](RELEASING.md) explains how versions are
  numbered.

## [0.11.0] - 2026-10-30

Conformance with the Poli Page API contract v1.3.0
([poli-page/api-contract](https://github.com/poli-page/api-contract)). See
[MIGRATION.md](MIGRATION.md#from-0100-to-0110).

### Changed

- **BREAKING**: `QUOTA_EXCEEDED` and `OVERAGE_CAP_EXCEEDED` (429) and
  `STORAGE_ACCESS_DENIED` (502) are no longer retried, even with a
  `Retry-After` header, and `isRetryable()` now returns `false` for them (it
  returned `true` for any 429 or 5xx). They last until the monthly reset or
  until the bucket access is restored. `RATE_LIMIT_EXCEEDED` and every other
  429 and 5xx are still retried. The retry loop and `isRetryable()` now
  follow one rule.
- **BREAKING**: `isRetryable()` is `false` for `DOWNLOAD_FAILED` whatever the
  storage status (it was `true` for a storage 5xx or 429), and for `aborted`.
  The presigned-URL download is never retried.
- **BREAKING**: `PoliPageErrorCode.DOWNLOAD_FAILED` is `"DOWNLOAD_FAILED"`
  (was `"download_failed"`), the SDK specification's code. It is a
  compile-time constant: code compiled against 0.10.0 has `"download_failed"`
  inlined, so recompile against the new version. Code that compares with the
  literal string must change.
- **BREAKING**: SDK error messages are the SDK specification's exact texts:
  - `network_error`: `Network request failed` (was `<METHOD> <path> failed:
    <JDK message>`);
  - `timeout`: `Request timed out after <ms>ms`, the configured
    `requestTimeout` (was `<METHOD> <path> timed out: <JDK message>`);
  - `aborted`: `Request was aborted` (was `<METHOD> <path> was interrupted`);
  - `invalid_options` for a missing or blank key: `apiKey is required`;
  - `DOWNLOAD_FAILED`: `Failed to download PDF: HTTP <status>` (was `Failed
    to download PDF from presigned URL: HTTP <status>`), and `Failed to
    download PDF: network error` when the download gets no answer.
  The JDK exception stays available as `getCause()`.
- **BREAKING**: A network failure or a timeout of the presigned-URL download
  (`render().pdf`, `pdfStream`, `downloadPdf`) is `DOWNLOAD_FAILED` with
  status `0` (was `network_error` or `timeout` from `render().pdf`, and
  `timeout` from `downloadPdf`).
- **BREAKING**: `RetryEvent.attempt()` is the number of the attempt about to
  start, 1-based like `RequestEvent.attempt()`: `2` for the first retry (was
  the 0-based index of the attempt that failed, `0`).
- **BREAKING**: `onResponse` fires on 2xx answers only, once the body is read,
  and `durationMs` covers the body (it fired on every answer, error statuses
  included, before the body was read).
- **BREAKING**: `onError` fires once with every error a call ends with: API
  errors, `network_error`, `timeout`, `aborted` (also for a cancelled async
  future), `DOWNLOAD_FAILED`, `invalid_response`, `io_error` and any other
  exception the call throws (it fired only on exhausted transport failures).
- A `Retry-After` header must be digits (delta-seconds) or an HTTP-date. A
  negative or fractional value (`-1`, `1.5`) is now ignored and the backoff
  applies (a negative value meant "retry at once"); a value too large for a
  `long` clamps to the 30 s cap.
- `requestTimeout` bounds each attempt as a whole: connecting, the headers and
  the body. The JDK's request timeout stops once the headers arrive, so a body
  that kept dripping could outlive it; it now fails the attempt with
  `timeout`, retried. It also bounds the presigned-URL download of
  `render().pdf` and `downloadPdf`.

### Fixed

- No hidden resends: `java.net.http` sends a `GET` again by itself (once up
  to JDK 21, up to 4 more times on later JDKs) when the connection closes
  before any answer, and any method, `POST /v1/render` included, when the JVM
  runs with `-Djdk.httpclient.enableAllMethodRetry=true`. The SDK now refuses
  those resends: the failure is a `network_error` that the SDK retries itself,
  counted by `maxRetries`, reported to `onRequest` and `onRetry`, and the
  presigned-URL download is sent once. Up to JDK 21 a `GET` and a `DELETE` now
  carry `Content-Length: 0`, as `HttpRequest.Builder.GET()` did up to JDK 18.
- The body of every API answer is read inside its attempt. A 2xx body cut
  mid-way is a `network_error` and a stalled one a `timeout`, both retried; an
  error answer whose body is cut or stalls keeps its status and request id
  (`INTERNAL_ERROR`, `HTTP <status>`, the read failure as `getCause()`) and is
  retried according to its status. A render whose 2xx answer is cut was
  already stored by the API; its retry can store a second document.
- A dropped connection while a `pdfStream()` body is read raises
  `DOWNLOAD_FAILED` (unchecked) from `read()`, not a raw `IOException`;
  `renderToFile` therefore throws `DOWNLOAD_FAILED` rather than `io_error`
  in that case.
- **BREAKING**: Cancelling a future of `renderAsync()`, `documentsAsync()` or
  `renderToFileAsync()` aborts the call: the attempt in flight, the wait
  before a retry or the download is cancelled and no further request is sent
  (it used to cancel only the returned future and let the retries and the
  download go on). `get()` / `join()` still throw `CancellationException`,
  now with the SDK's `aborted` error (`Request was aborted`) as its cause, and
  `onError` fires once with it (in a rare race, where an inner step fails at
  the same moment as the cancel, one extra `onError` can fire). A PDF
  stream that arrives after the cancel is closed; a cancel during
  `renderToFileAsync`'s copy closes the stream and stops the copy.
- `renderToFile` and `renderToFileAsync` write the PDF to a temporary file
  next to the target, then move it onto the target (atomically where the
  file system can). A call that fails or is cancelled never leaves a partial
  file: the target is either as it was or replaced by the complete PDF (a
  cancel that lands once the download is complete may still replace it), and
  the temporary file is removed. (They used to delete the target first, then
  write into it.) An `io_error` names the target path; the temporary file is
  in its cause.
- The JDK client's fixed 10 s connect timeout is gone: `requestTimeout`
  bounds the connect like the rest of the attempt. A connect that hung used to
  fail after 10 s with `Request timed out after <requestTimeout>ms`.
- A retry wait is never shorter than the delay: the blocking sleep and the
  async timer wait again for the rest when they wake early.
- An error answer's `Retry-After` larger than a `long` no longer falls back to
  the short backoff.
- Docs: the API does not deduplicate on `Idempotency-Key`. A render retried
  after a late 5xx, a `timeout` or a `network_error` can store a second
  document; the retries page and the README no longer say otherwise.

### Added

- Known error code `TEMPLATE_UNSAFE` (400: the template, a partial or an SVG
  asset holds an injection attempt; its message names it; not retried).
- An explicit `serialVersionUID` on every exception class. Exceptions
  serialized by 0.10.0, whose UID was computed, no longer deserialize.
- Exception constructors that take a cause: `PoliPageAuthException`,
  `PoliPageValidationException`, `PoliPageNotFoundException`,
  `PoliPageGoneException` and `PoliPageRateLimitException`.
- The API contract tests: `ContractTest` runs every SDK case of the API
  contract against a local mock server, on the blocking and the async facade.
  CI pins the contract by commit (`poli-page/api-contract` action) and
  Dependabot proposes each new version. Run it locally with
  `POLI_CONTRACT=<path to contract.json> ./mvnw test`.

## [0.10.0] - 2026-10-26

First release of the Java SDK, on the environments contract: an API key
carries its environment (`pp_{env}_…`, e.g. `pp_sandbox_…`, `pp_live_…`,
`pp_staging_…`) and a render uses the project's copy published in that
environment. No Java artifact was released before; the version follows the
other Poli Page SDKs, whose previous release is 0.9.x. The Removed and
Changed entries describe the difference from pre-release builds of this
repository (`1.0.0-SNAPSHOT`), which spoke the 0.9.x contract. Breaking,
with no deprecation window. See [MIGRATION.md](MIGRATION.md#from-09x-to-0100).

### Removed

- **BREAKING**: `render().preview` / `renderAsync().preview` and the
  `PreviewResult` type. The API removed `POST /v1/render/preview` (a call
  now gets `404`). `documents().preview(id)` stays.
- **BREAKING**: Inline mode: `InlineModeInput` and the sealed
  `RenderInput` interface.
- **BREAKING**: The `version` component and builder method of the render
  input, and with them draft rendering by an API key.
- **BREAKING**: The `version` component of `DocumentDescriptor`.
- **BREAKING**: `PoliPagePaymentRequiredException` (no route the SDK calls
  answers `402`; payment grace is `403 ORGANIZATION_PAYMENT_GRACE`).
- **BREAKING**: From `PoliPageErrorCode`: `VERSION_NOT_FOUND`,
  `INVALID_VERSION_FORMAT`, `VERSION_REQUIRED`,
  `INVALID_VERSION_FOR_KEY_ENV`, `MISSING_PROJECT_OR_TEMPLATE`, `GONE` (the
  API answers `410 DOCUMENT_GONE`) and `PAYMENT_REQUIRED`.

### Changed

- **BREAKING**: `ProjectModeInput` is renamed `RenderInput` (a record) and
  is the only render input. The request body holds only `project`,
  `template`, `data`, `metadata`, `format`, `orientation` and `locale`;
  unset optional fields are omitted. The SDK never sends an environment:
  the API resolves it from the key.
- **BREAKING**: Error codes come from the API's body: `code`, else
  `error`, else `unknown_error`; a body that is not JSON gives
  `INTERNAL_ERROR` with the real status. The SDK no longer infers a code
  from the HTTP status, so a `404 TEMPLATE_NOT_FOUND` surfaces as
  `TEMPLATE_NOT_FOUND` (not `NOT_FOUND`) and unknown codes pass through
  verbatim.
- `DocumentDescriptor.environment()` is any environment name the API
  returns (`sandbox`, `live`, `staging`, …), unchanged.
- **BREAKING**: Every `ThumbnailOptions` component is optional (`width` is
  an `Integer`), the builder no longer defaults `format` to `PNG`, and the
  SDK no longer checks `width`, `quality` or `pages` client-side: the API
  answers `400 VALIDATION_ERROR`. An unset option is not sent; with none
  set the body is `{}` (API defaults: 400 px wide `jpeg`).
- `documents().delete(id)` is documented as idempotent: the API answers
  `204` for an already-deleted document too.

### Added

- `documents().thumbnails(id)` and `documentsAsync().thumbnails(id)`
  without options.
- `ThumbnailFormat.WEBP`.
- `PoliPageErrorCode`: `PUBLISH_IN_PROGRESS` (503, retried like any 5xx,
  honouring `Retry-After`), `ENVIRONMENT_MISMATCH` (400),
  `PROJECT_NOT_IN_ENVIRONMENT` (404), `TEMPLATE_NOT_FOUND` (404),
  `DOCUMENT_GONE` (410), `ENVIRONMENT_PROTECTED` (403),
  `ORGANIZATION_PAYMENT_GRACE` (403), `EMPTY_DOCUMENT` (400),
  `STORAGE_ACCESS_DENIED` (502), `ORGANIZATION_MIGRATING` (503),
  `PROJECT_NOT_FOUND` (404), `TEMPLATE_ERROR` (400),
  `THUMBNAILS_NOT_AVAILABLE` (403), `RATE_LIMIT_EXCEEDED` (429),
  `RENDER_BODY_TOO_LARGE` (413), `DOCUMENT_TOO_LARGE` (413),
  `RENDER_TIMEOUT` (504), and the kept API code
  `PROJECT_REQUIRED_FOR_DOCUMENT` that was missing.
- The SDK surface, for Java 17 and later:
  - `PoliPageClient`, built with `PoliPageClient.builder()…build()`.
    Builder options: `apiKey` (required, checked for presence only),
    `baseUrl` (default `https://api.poli.page`), `maxRetries`,
    `retryDelay`, `requestTimeout`, and the `onRequest`, `onResponse`,
    `onRetry` and `onError` hooks.
  - Render facade: blocking `client.render().{pdf,pdfStream,document}`
    and async `client.renderAsync().{pdf,pdfStream,document}` returning
    `CompletableFuture<T>`; `client.renderToFile(input, path)` and
    `renderToFileAsync(...)` stream the PDF to disk.
  - Documents facade: blocking
    `client.documents().{get,preview,thumbnails,delete,downloadPdf}` and
    the async `client.documentsAsync()` counterparts.
  - `RenderInput` record (`project`, `template`, `data`, plus optional
    `metadata`, `format`, `orientation`, `locale` and a caller-chosen
    `idempotencyKey`), built with `RenderInput.builder()`.
  - Exception hierarchy rooted at the sealed
    `PoliPageException extends RuntimeException`, with
    `PoliPageAuthException`, `PoliPageNotFoundException`,
    `PoliPageGoneException`, `PoliPageValidationException`,
    `PoliPageRateLimitException`, `PoliPageNetworkException`,
    `PoliPageDownloadException` and `PoliPageInvalidOptionsException`.
    Each carries `code()`, `statusCode()`, `getMessage()` and
    `requestId()`.
  - `PoliPageErrorCode`: a constant for each of the 31 API codes plus the
    SDK codes (`network_error`, `timeout`, `aborted`, `invalid_options`,
    `download_failed`).
  - Retry loop: exponential backoff with jitter `[0.5, 1.5)`,
    `Retry-After` honoured up to 30s, an `Idempotency-Key` on every POST,
    cancellable via thread interruption (blocking) or
    `CompletableFuture.cancel(true)` (async).
- Runnable demo at `examples/demo` (`./scripts/demo`) exercising every
  public method against the API with a `sandbox` key: it renders
  `getting-started`/`welcome` with no version, checks a pasted key against
  the full-key format, and ends with the `not-found` step
  (`TEMPLATE_NOT_FOUND`, printing `code`, `statusCode`, `message` and
  `requestId`).
- Nightly `Integration` workflow running `./mvnw -B -P integration-tests
  verify` with the `POLI_PAGE_API_KEY` (and optional `POLI_PAGE_BASE_URL`)
  secret; without the key it logs a skip.

### Build & supply chain

- Java 17 floor. CI matrix: Java 17, 21, 25 on Linux; Java 21 on
  Windows and macOS.
- Maven build (`pom.xml`). The artifact is not on Maven Central yet:
  build it from source (see the README's Install section).
- Runtime dependencies: `org.slf4j:slf4j-api` ≥ 2.0,
  `com.fasterxml.jackson.core:jackson-databind` ≥ 2.17.
- `org.jspecify:jspecify` (nullability annotations) is also a
  dependency.
- `release` profile: GPG-signed main, sources and javadoc JARs for
  Maven Central publishing.
