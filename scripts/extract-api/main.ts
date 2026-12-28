// Extractor entry point for the Poli Page Java SDK docs site.
//
// Why this is a TypeScript script instead of a Java tool (javadoc / Doclet /
// JavaParser):
//
// The reference contract (see the SDK docs convention spec) defines the
// *output* shape, not the implementation. The Node SDK runs TypeDoc and
// transforms its JSON; for Java we'd run javadoc and parse XML/HTML, or
// embed a Doclet, or run JavaParser through Maven. All three add a build
// step that needs the JDK at docs-build time and complicates the GitHub
// Pages CI matrix.
//
// Instead, this script takes the names from the census of poli-page/api-contract
// (census.ts): every method, param and error code of the reference is one the
// contract knows, and the extractor fails on a name it cannot document. The
// signatures, param types and descriptions come from the Java sources and their
// Javadoc (java-source.ts). What stays hand-written here is each method's
// summary, return value and error list, and the types page.
//
// The Example block on every method page is read verbatim from
// `examples/<slug>.java` — the same file that's part of the SDK's
// canonical examples. No drift between docs and runnable code.
//
// It runs under Node 22.18+ as is (`node scripts/extract-api/main.ts`, what the
// tests do) and under tsx (the docs build).
import { readFileSync, writeFileSync, mkdirSync, rmSync } from 'node:fs';
import { join, dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { readContract, readSurfaceMap } from './census.ts';
import type { CensusMethod, Contract, SurfaceMap } from './census.ts';
import { javaConstants, javaMethod, javaRecord, readJava } from './java-source.ts';
import type { JavaMethod, JavaRecord, JavaValue } from './java-source.ts';

const HERE = dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = resolve(HERE, '..', '..');
const EXAMPLES_DIR = resolve(REPO_ROOT, 'examples');
const REFERENCE_OUT = resolve(REPO_ROOT, 'docs', 'src', 'content', 'docs', 'reference');
// The one method of PoliPageClient itself; the census has no namespace for it.
const CLIENT_SOURCE = 'src/main/java/page/poli/sdk/PoliPageClient.java';
const CLIENT_METHOD = 'renderToFile';

interface Param {
  readonly name: string;
  readonly type: string;
  readonly required: boolean;
  readonly description: string;
}

interface Entry {
  readonly summary: string; // lede; first sentence used for description
  readonly returns: string;
  readonly errorCodes: readonly string[];
}

interface Method extends Entry {
  readonly slug: string;
  readonly displayName: string; // e.g. "render().pdf"
  readonly signature: string;
  readonly params: readonly Param[];
  readonly takesInput: boolean; // params are the fields of its RenderInput
}

interface ErrorRow {
  readonly code: string;
  readonly when: string;
}

interface Errors {
  readonly sdk: readonly ErrorRow[];
  readonly api: readonly ErrorRow[];
}

// Per-method error codes: every code the method can raise, per the API
// specification's errors of its route.
//
// Auth codes of every API call. The builder only rejects a blank key, so a key
// without the `pp_` prefix reaches the API and gets MISSING_API_KEY; a purged
// organization refuses every request.
const AUTH_ERRORS = ['MISSING_API_KEY', 'INVALID_API_KEY', 'API_KEY_EXPIRED', 'ORGANIZATION_PURGED'];
// Org-state gates the API applies to every call that is not a GET.
const WRITE_GATE_ERRORS = ['ORGANIZATION_PAYMENT_GRACE', 'ORGANIZATION_CANCELLED', 'ORGANIZATION_MIGRATING'];
// Server and transport codes of every API call. `unknown_error` is an error
// body without a code; `aborted` is a caller interrupt.
const SERVER_ERRORS = ['STORAGE_ACCESS_DENIED', 'INTERNAL_ERROR', 'unknown_error', 'timeout', 'network_error', 'aborted'];
// POST /v1/render. RATE_LIMIT_EXCEEDED: of the routes the SDK calls, the API
// limits the rate of this one, /v1/preview and the thumbnails. MISSING_DATA,
// MISSING_TEMPLATE_SLUG, PROJECT_REQUIRED_FOR_DOCUMENT and ENVIRONMENT_MISMATCH
// are left out: RenderInput always sends a non-blank project and template and a
// data object, and never an environment.
const RENDER_DOCUMENT_ERRORS = [
  ...AUTH_ERRORS, ...WRITE_GATE_ERRORS,
  'RATE_LIMIT_EXCEEDED', 'VALIDATION_ERROR', 'RENDER_BODY_TOO_LARGE',
  'PROJECT_NOT_FOUND', 'PROJECT_NOT_IN_ENVIRONMENT', 'TEMPLATE_NOT_FOUND',
  'TEMPLATE_ERROR', 'TEMPLATE_UNSAFE', 'EMPTY_DOCUMENT', 'DOCUMENT_TOO_LARGE', 'UNSUPPORTED_FEATURE', 'RENDER_TIMEOUT',
  'QUOTA_EXCEEDED', 'OVERAGE_CAP_EXCEEDED', 'PUBLISH_IN_PROGRESS',
  ...SERVER_ERRORS, 'invalid_response',
];
// The render, then the presigned-URL download: DOWNLOAD_FAILED for a non-2xx
// answer, no answer or a body cut mid-way; aborted is already listed.
const RENDER_PDF_ERRORS = [...RENDER_DOCUMENT_ERRORS, 'DOWNLOAD_FAILED'];
// POST /v1/preview: the render's codes, the write gate's and the rate limiter's
// included, without the quota's (nothing is stored); its answer is HTML, read as
// text, so never invalid_response.
const RENDER_PREVIEW_ERRORS = RENDER_DOCUMENT_ERRORS.filter(
  (code) => !['QUOTA_EXCEEDED', 'OVERAGE_CAP_EXCEEDED', 'invalid_response'].includes(code),
);
// GET /v1/documents/:id and /preview: reads, so no write gate and no rate limiter.
const DOCUMENT_READ_ERRORS = [...AUTH_ERRORS, 'DOCUMENT_NOT_FOUND', 'FORBIDDEN', 'DOCUMENT_GONE', ...SERVER_ERRORS];

// GET /v1/documents/:id/proof: unlike the other reads it also answers for a deleted
// or expired document, so no DOCUMENT_GONE. A document with no recorded hash gets
// PROOF_NOT_AVAILABLE; a signing outage gets PROOF_SIGNING_UNAVAILABLE.
const DOCUMENT_PROOF_ERRORS = [
  ...AUTH_ERRORS, 'DOCUMENT_NOT_FOUND', 'FORBIDDEN', 'PROOF_NOT_AVAILABLE',
  'PROOF_SIGNING_UNAVAILABLE', ...SERVER_ERRORS, 'invalid_response',
];
// POST /v1/integrity/verify: a read by POST, so the write gate does not apply.
const DOCUMENT_VERIFY_ERRORS = [
  ...AUTH_ERRORS, 'FORBIDDEN', 'VALIDATION_ERROR', ...SERVER_ERRORS, 'invalid_response',
];

// The hand-written part of each method page, keyed by census name, in page order.
const ENTRIES: Readonly<Record<string, Entry>> = {
  'render.pdf': {
    summary: 'Render the given input as a PDF and return the raw bytes. Two HTTP hops under the hood: POST /v1/render to produce a stored document, then GET presignedPdfUrl to fetch the bytes.',
    returns: '`byte[]` — the rendered PDF bytes.',
    errorCodes: RENDER_PDF_ERRORS,
  },
  'render.pdfStream': {
    summary: 'Render the given input as a PDF and return a streaming body. Use this for large documents to avoid buffering the full byte array in memory. The returned InputStream owns the underlying HTTP connection — wrap the call in try-with-resources.',
    returns: '`InputStream` reading the PDF body — caller must close.',
    errorCodes: RENDER_PDF_ERRORS,
  },
  'render.document': {
    summary: 'Render the given input and return the stored document descriptor without downloading the PDF. Useful when you want to persist documentId and download on demand later.',
    returns: '`DocumentDescriptor` — includes documentId, presignedPdfUrl (15-minute TTL), metadata.',
    errorCodes: RENDER_DOCUMENT_ERRORS,
  },
  'render.preview': {
    summary: 'Render the input as an HTML preview and return it with its page count. Nothing is stored and no PDF is made: one POST /v1/preview, retried like a render.',
    returns: '`DocumentPreviewResult`: html plus pageCount (from the X-Document-Page-Count header, 0 if missing or malformed).',
    errorCodes: RENDER_PREVIEW_ERRORS,
  },
  'documents.get': {
    summary: 'Retrieve a stored document descriptor with a fresh presignedPdfUrl.',
    returns: '`DocumentDescriptor` — with a freshly signed presignedPdfUrl.',
    errorCodes: [...DOCUMENT_READ_ERRORS, 'invalid_response'],
  },
  'documents.preview': {
    summary: 'Fetch the stored document\'s HTML preview body and page count.',
    returns: '`DocumentPreviewResult` — html plus pageCount (from the X-Document-Page-Count header).',
    errorCodes: DOCUMENT_READ_ERRORS,
  },
  'documents.thumbnails': {
    summary: 'Request page thumbnails of the stored document. Every option is optional; thumbnails(id) uses the API defaults (400 px wide jpeg, every page).',
    returns: '`List<Thumbnail>` — base64-encoded images, one per requested page.',
    errorCodes: [
      ...AUTH_ERRORS, ...WRITE_GATE_ERRORS,
      'DOCUMENT_NOT_FOUND', 'FORBIDDEN', 'DOCUMENT_GONE', 'THUMBNAILS_NOT_AVAILABLE',
      'RATE_LIMIT_EXCEEDED', 'VALIDATION_ERROR', 'UNSUPPORTED_FEATURE', 'QUOTA_EXCEEDED', 'OVERAGE_CAP_EXCEEDED',
      ...SERVER_ERRORS, 'invalid_response',
    ],
  },
  'documents.delete': {
    summary: 'Soft-delete a stored document. Idempotent: deleting an already-deleted document also succeeds (204). Subsequent get / preview calls throw PoliPageGoneException (HTTP 410, DOCUMENT_GONE).',
    returns: '`void` — no body on success.',
    errorCodes: [
      ...AUTH_ERRORS, ...WRITE_GATE_ERRORS,
      'DOCUMENT_NOT_FOUND', 'FORBIDDEN', 'ENVIRONMENT_PROTECTED', ...SERVER_ERRORS,
    ],
  },
  'documents.proof': {
    summary: 'Fetch the proof of a stored document\'s generation: the proof and the same payload signed by Poli Page as a compact JWS (ES256). It also answers for a deleted or expired document. The SDK does not verify the signature; use a JOSE library with /.well-known/jwks.json.',
    returns: '`DocumentProofResult`: proof (iss, iat, type, version, document, hashes, engineVersion) and jws.',
    errorCodes: DOCUMENT_PROOF_ERRORS,
  },
  'documents.verify': {
    summary: 'Find the documents of your key\'s scope whose PDF has this SHA-256, newest first. No match is an empty list. documents().verifyBytes(bytes) and documents().verifyFile(path) hash locally, then call verify; the file is never uploaded.',
    returns: '`VerifyResult`: matches, a list of IntegrityMatch.',
    errorCodes: [...DOCUMENT_VERIFY_ERRORS, 'io_error'],
  },
  'auth.whoami': {
    summary: 'Who the client\'s API key is: how it authenticates, the key and its organization. A cheap call (GET /v1/me) to check a key before relying on it.',
    returns: '`Identity`: auth, key and org; key and org are null when the request has none.',
    errorCodes: [...AUTH_ERRORS, ...SERVER_ERRORS, 'invalid_response'],
  },
  renderToFile: {
    summary: 'Render the input as a PDF and stream the bytes directly to path, overwriting any existing file. Convenience over render().pdfStream + manual copy.',
    returns: '`void` — the file is closed before the method returns, even on failure.',
    errorCodes: [...RENDER_PDF_ERRORS, 'io_error'],
  },
};

// The one code no list of the census or of the SDK's constants has.
const UNKNOWN_ERROR: ErrorRow = {
  code: 'unknown_error',
  when: 'The API returned an error body with neither a code nor an error field. The HTTP status is kept.',
};

const TYPES = [
  { name: 'PoliPageClient', kind: 'class', summary: 'Entry point of the SDK. Constructed via PoliPageClient.builder().' },
  { name: 'PoliPageClient.Builder', kind: 'class', summary: 'Fluent builder for PoliPageClient. The only required field is apiKey.' },
  { name: 'Render', kind: 'class', summary: 'Blocking render facade. Obtained via client.render().' },
  { name: 'RenderAsync', kind: 'class', summary: 'Asynchronous counterpart of Render. Each method returns a `CompletableFuture` of the blocking facade\'s return type.' },
  { name: 'Auth', kind: 'class', summary: 'Blocking identity facade. Obtained via client.auth().' },
  { name: 'AuthAsync', kind: 'class', summary: 'Asynchronous counterpart of Auth.' },
  { name: 'Identity', kind: 'record', summary: 'Result of auth().whoami(): auth (IdentityAuth), key (IdentityKey, may be null) and org (IdentityOrg, may be null).' },
  { name: 'Documents', kind: 'class', summary: 'Blocking stored-documents facade. Obtained via client.documents().' },
  { name: 'DocumentsAsync', kind: 'class', summary: 'Asynchronous counterpart of Documents.' },
  { name: 'RenderInput', kind: 'record', summary: 'Render against a stored project + template by slug, using the copy published in the API key\'s environment. project, template, data required; metadata, format, orientation, locale optional. Constructed via builder().' },
  { name: 'DocumentDescriptor', kind: 'record', summary: 'Stored document descriptor returned by render().document and documents().get. Includes documentId, environment (any environment name), sha256 (null when the API has none), presignedPdfUrl (15-minute TTL), metadata.' },
  { name: 'DocumentPreviewResult', kind: 'record', summary: 'Result of render().preview and documents().preview. Carries html and pageCount.' },
  { name: 'DocumentProofResult', kind: 'record', summary: 'Result of documents().proof: proof (DocumentProof, with DocumentProofDocument and DocumentProofHashes) and the same payload signed as a compact JWS.' },
  { name: 'VerifyResult', kind: 'record', summary: 'Result of documents().verify: matches, a list of IntegrityMatch (documentId, projectSlug, templateSlug, environment, createdAt, state).' },
  { name: 'Thumbnail', kind: 'record', summary: 'One page thumbnail: page (1-based), width, height, contentType, base64-encoded data.' },
  { name: 'ThumbnailOptions', kind: 'record', summary: 'Options for documents().thumbnails. Every option is optional (API defaults: 400 px wide jpeg); quality applies to jpeg only; pages restricts rendering. No client-side bounds check.' },
  { name: 'ThumbnailFormat', kind: 'enum', summary: 'PNG, JPEG or WEBP. Wire form is lowercase.' },
  { name: 'RetryEvent', kind: 'record', summary: 'Event passed to the onRetry hook before each retry sleep. attempt, delay, statusCode, reason.' },
  { name: 'PoliPageErrorCode', kind: 'class', summary: 'String constants for the known API error codes plus SDK-internal codes. The code is an open set: an unknown code reaches you unchanged.' },
];

function readVersionFromPom(): string {
  const pom = readFileSync(join(REPO_ROOT, 'pom.xml'), 'utf8');
  const match = pom.match(/<version>([^<]+)<\/version>/);
  if (!match) throw new Error('extractor: could not find <version> in pom.xml');
  return match[1] ?? '0.0.0';
}

function firstSentence(s: string): string {
  const trimmed = s.trim().replace(/\s+/g, ' ');
  const idx = trimmed.indexOf('. ');
  return idx > 0 ? trimmed.slice(0, idx + 1) : trimmed;
}

function escapeFrontmatter(s: string): string {
  // A double-quoted YAML scalar: a bare one breaks on a ': ' in the sentence.
  return JSON.stringify(s.replace(/\n/g, ' ').slice(0, 150));
}

// The census names without a Java page entry, and the entries it does not have.
function assertEntriesMatchCensus(contract: Contract): void {
  const census = new Set(contract.sdkMethods.map((m) => m.method));
  for (const name of census) {
    if (!(name in ENTRIES)) throw new Error(`extractor: no documentation entry for ${name}`);
  }
  for (const name of Object.keys(ENTRIES)) {
    if (name !== CLIENT_METHOD && !census.has(name)) {
      throw new Error(`extractor: ${name} is documented but not in the census`);
    }
  }
}

function takesInput(method: JavaMethod): boolean {
  return method.args.some((arg) => arg.type === 'RenderInput');
}

// One row per census param: a method argument, or a field of its RenderInput.
// Without a census entry (renderToFile), one row per argument.
function paramRows(
  method: JavaMethod,
  census: CensusMethod | undefined,
  surface: SurfaceMap,
  renderInput: JavaRecord,
): Param[] {
  const row = (value: JavaValue, required: boolean, docs: ReadonlyMap<string, string>): Param => {
    const description = docs.get(value.name);
    if (!description) {
      throw new Error(`extractor: no Javadoc for the param ${value.name} of ${census?.method ?? method.name}`);
    }
    return { name: value.name, type: value.type, required, description };
  };
  if (!census) return method.args.map((arg) => row(arg, true, method.paramDocs));

  const fields = takesInput(method) ? renderInput.components : [];
  const rows = census.params.map((param) => {
    const arg = method.args.find((a) => a.name === param.name || surface.params[a.type] === param.name);
    if (arg) return row(arg, param.required, method.paramDocs);
    const field = fields.find((f) => f.name === param.name);
    if (field) return row(field, param.required, renderInput.paramDocs);
    throw new Error(`extractor: ${census.method}: no Java argument or record field for the census param ${param.name}`);
  });
  // The params the SDK adds of its own, such as the idempotency key.
  const local = fields.filter((f) => surface.localParams.includes(f.name));
  return [...rows, ...local.map((f) => row(f, false, renderInput.paramDocs))];
}

function sourceFile(surface: SurfaceMap, type: string): string {
  const file = surface.files.find((f) => f.endsWith(`/${type}.java`));
  if (!file) throw new Error(`extractor: surface.map lists no ${type}.java`);
  return join(REPO_ROOT, file);
}

function buildMethods(contract: Contract, surface: SurfaceMap): Method[] {
  const renderInput = javaRecord(readJava(sourceFile(surface, 'RenderInput')), 'RenderInput');
  return Object.entries(ENTRIES).map(([name, entry]) => {
    const [namespace, member] = name === CLIENT_METHOD ? [undefined, name] : name.split('.');
    const file = namespace
      ? sourceFile(surface, surface.types[namespace]![0]!)
      : join(REPO_ROOT, CLIENT_SOURCE);
    const method = javaMethod(readJava(file), member!);
    if (!method) throw new Error(`extractor: no documented Java method for ${name}`);
    const args = method.args.map((a) => `${a.type} ${a.name}`).join(', ');
    const census = contract.sdkMethods.find((m) => m.method === name);
    return {
      ...entry,
      slug: name.replace(/([a-z0-9])([A-Z])/g, '$1-$2').replace('.', '-').toLowerCase(),
      displayName: namespace ? `${namespace}().${member}` : name,
      signature: `${method.returnType} ${method.name}(${args})`,
      params: paramRows(method, census, surface, renderInput),
      takesInput: census !== undefined && takesInput(method),
    };
  });
}

// The census codes, each with the Javadoc of its PoliPageErrorCode constant. An
// SDK code the API also answers (PROJECT_REQUIRED_FOR_DOCUMENT) is an API row.
function buildErrors(contract: Contract, surface: SurfaceMap): Errors {
  const constants = javaConstants(surface.codes.map((f) => readJava(join(REPO_ROOT, f))).join('\n'));
  const row = (code: string): ErrorRow => {
    const when = constants.get(code);
    if (!when) throw new Error(`extractor: PoliPageErrorCode has no documented constant for ${code}`);
    return { code, when };
  };
  const api = Object.keys({ ...contract.policy.apiCodes, ...contract.reservedCodes }).sort();
  const sdk = Object.keys(contract.policy.sdkErrors).filter((code) => !api.includes(code));
  return { sdk: [...sdk.map(row), UNKNOWN_ERROR], api: api.map(row) };
}

function methodMdx(m: Method): string {
  const example = readFileSync(join(EXAMPLES_DIR, `${m.slug}.java`), 'utf8').trimEnd();
  const description = escapeFrontmatter(firstSentence(m.summary));
  const paramsNote = m.takesInput
    ? 'Fields of `RenderInput`, set through `RenderInput.builder()`.\n\n'
    : '';
  const paramsBlock = m.params.length === 0
    ? ''
    : `\n## Parameters\n\n${paramsNote}<ParamsTable params={${JSON.stringify(m.params)}} />\n`;
  const errorsBlock = m.errorCodes.length === 0
    ? ''
    : `\n## Errors\n\n<ErrorTable errors={${JSON.stringify(
        m.errorCodes.map((code) => ({ code, when: 'See [errors](../../../production/errors/) for the full description.' })),
      )}} />\n`;

  return `---
title: ${m.displayName}
description: ${description}
sidebar:
  label: ${m.displayName}
---

import MethodSignature from '@preset/components/MethodSignature.astro';
import ParamsTable from '@preset/components/ParamsTable.astro';
import ErrorTable from '@preset/components/ErrorTable.astro';

<MethodSignature lang="java" code={\`${m.signature}\`} />

${m.summary}

${paramsBlock}
## Returns

${m.returns}
${errorsBlock}
## Example

\`\`\`java
${example}
\`\`\`

## See also
- [Errors](../../../production/errors/)
- [Configuration](../../../concepts/configuration/)
`;
}

function clientMdx(): string {
  return `---
title: Client
description: The PoliPageClient class — the only entry point to the Java SDK.
---

import MethodSignature from '@preset/components/MethodSignature.astro';

<MethodSignature lang="java" code={\`PoliPageClient client = PoliPageClient.builder().apiKey(apiKey).build()\`} />

Entry point of the Poli Page SDK for Java. Instances are immutable and thread-safe — reuse one client per application rather than creating one per request.

## Construction

The client is built via the static \`builder()\` method. The only required field is \`apiKey\`; every other option has a documented default. See [\`Configuration\`](../../concepts/configuration/) for the full list and [\`PoliPageClient.Builder\`](../types/) for every setter.

## Facades

The client exposes six cached facade instances:

- [\`render()\`](../methods/render-pdf/) — blocking render facade (PDF, stream, document, preview).
- [\`renderAsync()\`](../methods/render-pdf/) — asynchronous counterpart; methods return \`CompletableFuture<T>\`.
- [\`documents()\`](../methods/documents-get/) - blocking stored-documents facade (get, preview, thumbnails, delete, proof, verify).
- [\`documentsAsync()\`](../methods/documents-get/) — asynchronous counterpart.
- [\`auth()\`](../methods/auth-whoami/): blocking identity facade (whoami).
- [\`authAsync()\`](../methods/auth-whoami/): asynchronous counterpart.

The convenience helpers [\`renderToFile\`](../methods/render-to-file/) and \`renderToFileAsync\` live directly on \`PoliPageClient\`.

## See also
- [Types](../types/)
- [Errors](../errors/)
- [Runtime support](../runtime-support/)
`;
}

function typesMdx(): string {
  const sections = TYPES.map((t) => `### \`${t.name}\` (${t.kind})\n\n${t.summary}\n`).join('\n');
  return `---
title: Types
description: Public types and classes exported from page.poli.sdk.
---

The Java SDK exposes the types below across the \`page.poli.sdk\`, \`page.poli.sdk.input\`, \`page.poli.sdk.model\`, and \`page.poli.sdk.exception\` packages.

${sections}

For exception subclasses (\`PoliPageException\` and the eight final subclasses), see [errors](../errors/). For the full Javadoc, see [the source on GitHub](https://github.com/poli-page/sdk-java/blob/main/src/main/java/page/poli/sdk/).
`;
}

function errorsMdx(errors: Errors): string {
  return `---
title: Errors
description: All error codes raised by PoliPageException, grouped by source.
---

import ErrorTable from '@preset/components/ErrorTable.astro';

Every failure thrown by the SDK is a \`PoliPageException\` (a \`RuntimeException\`). The hierarchy is sealed; pattern-match exhaustively against the eight final subclasses plus the base. SDK-internal codes are lowercase; codes from the API are SCREAMING_SNAKE_CASE.

## Exception subclasses

The sealed permits are: \`PoliPageAuthException\` (401/403), \`PoliPageNotFoundException\` (404), \`PoliPageGoneException\` (410), \`PoliPageValidationException\` (400/422), \`PoliPageRateLimitException\` (429, exposes \`retryAfter()\`), \`PoliPageNetworkException\` (transport, no HTTP status), \`PoliPageDownloadException\` (presigned URL fetch), \`PoliPageInvalidOptionsException\` (client builder validation). The base \`PoliPageException\` is also concrete for the unmapped tail.

## SDK-internal codes

<ErrorTable errors={${JSON.stringify(errors.sdk)}} />

## API codes

<ErrorTable errors={${JSON.stringify(errors.api)}} />
`;
}

function runtimeSupportMdx(version: string): string {
  return `---
title: Runtime support
description: Supported JVM versions and operating systems for page.poli:sdk v${version}.
---

import RuntimeMatrix from '@preset/components/RuntimeMatrix.astro';

The Java SDK targets Java 17 LTS and is built and tested against the matrix below.

<RuntimeMatrix matrix={{
  runtimes: ['17', '21', '25'],
  os: ['linux', 'macos', 'windows'],
  cells: {
    '17': { linux: 'tested', macos: 'supported', windows: 'supported' },
    '21': { linux: 'tested', macos: 'tested', windows: 'tested' },
    '25': { linux: 'tested', macos: 'supported', windows: 'supported' },
  },
}} />

The minimum supported JVM is **Java 17**. The SDK uses sealed interfaces, records, and pattern-matching switch — none of which compile under earlier releases.

## Why these versions

The matrix tracks Java's LTS cadence — Java 17 stays as the floor; Java 21 is the full-OS matrix anchor; Java 25 is the latest LTS.
`;
}

function metaJson(version: string, methods: readonly Method[], errors: Errors): string {
  const now = new Date().toISOString();
  return JSON.stringify({
    language: 'java',
    package: { kind: 'maven', name: 'page.poli:sdk', version },
    extractedAt: now,
    extractorVersion: '0.1.0',
    client: { name: 'PoliPageClient', kind: 'class' },
    methods: methods.map((m) => ({ slug: m.slug, name: m.displayName })),
    errors: [...errors.sdk, ...errors.api].map((e) => ({ code: e.code })),
  }, null, 2) + '\n';
}

// Every code on a method page must be on the errors page, once.
function assertMethodErrorCodes(methods: readonly Method[], errors: Errors): void {
  const documented = new Set([...errors.sdk, ...errors.api].map((e) => e.code));
  for (const m of methods) {
    const undocumented = m.errorCodes.filter((code) => !documented.has(code));
    if (undocumented.length > 0 || new Set(m.errorCodes).size !== m.errorCodes.length) {
      throw new Error(`extractor: ${m.slug} error codes are duplicated or not on the errors page (${undocumented.join(', ')})`);
    }
  }
}

async function run(): Promise<void> {
  // Everything that can fail on a name comes before the previous output goes.
  const contract = await readContract(REPO_ROOT);
  const surface = readSurfaceMap(REPO_ROOT);
  assertEntriesMatchCensus(contract);
  const methods = buildMethods(contract, surface);
  const errors = buildErrors(contract, surface);
  assertMethodErrorCodes(methods, errors);
  const version = readVersionFromPom();
  // Rendered first: a missing example file fails here too.
  const methodPages = methods.map((m) => [m.slug, methodMdx(m)] as const);

  // 1. Clear previous output.
  rmSync(REFERENCE_OUT, { recursive: true, force: true });
  mkdirSync(join(REFERENCE_OUT, 'methods'), { recursive: true });

  // 2. Emit each page.
  writeFileSync(join(REFERENCE_OUT, 'client.mdx'), clientMdx(), 'utf8');
  for (const [slug, page] of methodPages) {
    writeFileSync(join(REFERENCE_OUT, 'methods', `${slug}.mdx`), page, 'utf8');
  }
  writeFileSync(join(REFERENCE_OUT, 'types.mdx'), typesMdx(), 'utf8');
  writeFileSync(join(REFERENCE_OUT, 'errors.mdx'), errorsMdx(errors), 'utf8');
  writeFileSync(join(REFERENCE_OUT, 'runtime-support.mdx'), runtimeSupportMdx(version), 'utf8');
  writeFileSync(join(REFERENCE_OUT, '_meta.json'), metaJson(version, methods, errors), 'utf8');

  console.log(`extractor: wrote ${REFERENCE_OUT}`);
}

await run();
