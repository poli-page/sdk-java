// The names the reference is built from: the census of poli-page/api-contract
// (contract.json) and surface.map, which points at the Java sources holding them.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

export interface CensusParam {
  readonly name: string;
  readonly required: boolean;
}

export interface CensusMethod {
  readonly method: string; // e.g. "render.pdf"
  readonly route: string; // e.g. "POST /v1/render"
  readonly params: readonly CensusParam[];
}

export interface Contract {
  readonly sdkMethods: readonly CensusMethod[];
  readonly errors: readonly { readonly method: string; readonly route: string; readonly code: string }[];
  readonly reservedCodes: Readonly<Record<string, number>>;
  readonly policy: {
    readonly apiCodes: Readonly<Record<string, number>>;
    readonly sdkErrors: Readonly<Record<string, unknown>>;
  };
}

export interface SurfaceMap {
  readonly files: readonly string[];
  readonly types: Readonly<Record<string, readonly string[]>>; // namespace -> facades
  readonly codes: readonly string[];
  readonly params: Readonly<Record<string, string>>; // Java type -> census param
  readonly localParams: readonly string[];
}

export function readSurfaceMap(root: string): SurfaceMap {
  return JSON.parse(readFileSync(join(root, 'surface.map'), 'utf8')) as SurfaceMap;
}

// POLI_CONTRACT names contract.json, as for the tests; without it (the docs
// build) the file is read from the commit api-contract.pin names.
export async function readContract(root: string): Promise<Contract> {
  const path = process.env['POLI_CONTRACT'];
  if (path) return JSON.parse(readFileSync(path, 'utf8')) as Contract;
  const sha = readFileSync(join(root, 'api-contract.pin'), 'utf8').split(' ')[0];
  const url = `https://raw.githubusercontent.com/poli-page/api-contract/${sha}/contract.json`;
  return JSON.parse(await download(url)) as Contract;
}

const RETRIES = 6;

// A network error, a 429 or a 5xx is tried again for about a minute, as in the workflows.
async function download(url: string): Promise<string> {
  for (let retry = 0; ; retry++) {
    try {
      const response = await fetch(url, { signal: AbortSignal.timeout(30_000) });
      if (response.ok) return await response.text();
      if (retry === RETRIES || (response.status !== 429 && response.status < 500)) {
        throw new HttpError(`extractor: GET ${url} answered ${response.status}`);
      }
    } catch (error) {
      if (retry === RETRIES || error instanceof HttpError) throw error;
    }
    await new Promise((resolve) => setTimeout(resolve, 1000 * 2 ** retry));
  }
}

class HttpError extends Error {}
