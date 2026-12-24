// What the reference takes from the Java sources: signatures, record components,
// error constants and their Javadoc. It reads the shapes this SDK writes
// (a Javadoc right above each public declaration), not Java at large.
import { readFileSync } from 'node:fs';

export interface JavaValue {
  readonly name: string;
  readonly type: string;
}

export interface JavaMethod {
  readonly returnType: string;
  readonly name: string;
  readonly args: readonly JavaValue[];
  readonly paramDocs: ReadonlyMap<string, string>;
}

export interface JavaRecord {
  readonly components: readonly JavaValue[];
  readonly paramDocs: ReadonlyMap<string, string>;
}

// A Javadoc comment (group 1) and the annotations that may follow it.
const DOC = String.raw`\/\*\*((?:(?!\*\/)[\s\S])*)\*\/\s*(?:@[\w.]+(?:\([^)]*\))?\s+)*`;
const ANNOTATION = /@[\w.]+(?:\([^)]*\))?\s*/g;

export function readJava(path: string): string {
  return readFileSync(path, 'utf8').replace(/\r\n/g, '\n');
}

// Javadoc markup to the plain text the page components print.
function plain(text: string): string {
  return text
    .replace(/\{@(?:code|literal)\s+((?:[^{}]|\{[^{}]*\})*)\}/g, '$1')
    .replace(
      /\{@link(?:plain)?\s+([^\s}(]+(?:\([^)]*\))?)(?:\s+([^}]*))?\}/g,
      (_, ref: string, label?: string) => label ?? ref.replace(/^#/, '').replace('#', '.'),
    )
    .replace(/<\/?(?:p|ul|ol|li|strong|em|br)\s*\/?>/g, '')
    .replace(/\s+/g, ' ')
    .trim();
}

function javadoc(raw: string): { text: string; paramDocs: Map<string, string> } {
  const body = raw.split('\n').map((line) => line.replace(/^\s*\*? ?/, '')).join('\n');
  const [description = '', ...tags] = body.split(/^(?=@\w)/m);
  const paramDocs = new Map<string, string>();
  for (const tag of tags) {
    const param = /^@param\s+(\w+)\s+([\s\S]*)$/.exec(tag);
    if (param) paramDocs.set(param[1]!, plain(param[2]!));
  }
  return { text: plain(description), paramDocs };
}

// "@Nullable Map<String, Object> data, String id" -> one value per top-level comma.
function values(list: string): JavaValue[] {
  return list
    .replace(ANNOTATION, '')
    .split(/,(?![^<]*>)/)
    .map((part) => part.trim())
    .filter((part) => part !== '')
    .map((part) => {
      const space = part.lastIndexOf(' ');
      return { type: part.slice(0, space).trim(), name: part.slice(space + 1) };
    });
}

/** The public method of this name; of its overloads, the one with the most arguments. */
export function javaMethod(source: string, name: string): JavaMethod | undefined {
  const declaration = new RegExp(
    String.raw`${DOC}public\s+([\w.<>\[\], ?]+?)\s+${name}\s*\(([^)]*)\)`,
    'g',
  );
  return [...source.matchAll(declaration)]
    .map((m) => ({ returnType: m[2]!, name, args: values(m[3]!), paramDocs: javadoc(m[1]!).paramDocs }))
    .sort((a, b) => b.args.length - a.args.length)[0];
}

export function javaRecord(source: string, name: string): JavaRecord {
  const header = new RegExp(String.raw`${DOC}public\s+record\s+${name}\s*\(`).exec(source);
  if (!header) throw new Error(`extractor: no documented record ${name}`);
  const start = header.index + header[0].length;
  let end = start;
  for (let depth = 1; depth > 0 && end < source.length; end++) {
    if (source[end] === '(') depth++;
    if (source[end] === ')') depth--;
  }
  return { components: values(source.slice(start, end - 1)), paramDocs: javadoc(header[1]!).paramDocs };
}

/** Each documented String constant: its value and its Javadoc. */
export function javaConstants(source: string): Map<string, string> {
  const constant = new RegExp(String.raw`${DOC}public static final String \w+\s*=\s*"([^"]*)";`, 'g');
  return new Map([...source.matchAll(constant)].map((m) => [m[2]!, javadoc(m[1]!).text]));
}
