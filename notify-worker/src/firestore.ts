/** A Firestore document as a plain object. */
export type Doc = Record<string, unknown>;

type Value = Record<string, unknown>;

/** Minimal client for the Firestore REST API, authorized as the service account. */
export class Firestore {
  private readonly root: string;
  private readonly url: string;

  constructor(projectId: string, private readonly token: string) {
    this.root = `projects/${projectId}/databases/(default)/documents`;
    this.url = `https://firestore.googleapis.com/v1/${this.root}`;
  }

  /**
   * Reads several documents with one request, but only [fields]: trips and
   * users carry their photos as blobs of up to 1 MiB, which the Worker must
   * neither download nor parse. Missing documents are null.
   */
  async getAll(paths: string[], fields: string[]): Promise<(Doc | null)[]> {
    const names = paths.map((path) => this.name(path));
    const results = await this.request<{ found?: { name: string; fields?: Record<string, Value> } }[]>(
      ":batchGet",
      { documents: names, mask: { fieldPaths: fields } },
    );
    const found = new Map(results.flatMap((r) => (r.found ? [[r.found.name, decodeFields(r.found.fields)]] : [])));
    return names.map((name) => found.get(name) ?? null);
  }

  /** Creates or replaces all [docs] with one request. */
  async setAll(docs: { path: string; data: Doc }[]): Promise<void> {
    await this.commit(docs.map(({ path, data }) => ({ update: { name: this.name(path), fields: encodeFields(data) } })));
  }

  /** Removes values from the array [field] of several documents with one request. */
  async removeFromArrays(field: string, removals: { path: string; values: string[] }[]): Promise<void> {
    await this.commit(
      removals.map(({ path, values }) => ({
        transform: {
          document: this.name(path),
          fieldTransforms: [{ fieldPath: field, removeAllFromArray: { values: values.map(encode) } }],
        },
      })),
    );
  }

  private name(path: string): string {
    return `${this.root}/${path}`;
  }

  private async commit(writes: unknown[]): Promise<void> {
    if (writes.length > 0) await this.request(":commit", { writes });
  }

  private async request<T>(suffix: string, body: unknown): Promise<T> {
    const response = await fetch(this.url + suffix, {
      method: "POST",
      headers: { authorization: `Bearer ${this.token}`, "content-type": "application/json" },
      body: JSON.stringify(body),
    });
    if (!response.ok) throw new Error(`Firestore ${suffix} failed: ${response.status}`);
    return response.json<T>();
  }
}

function encodeFields(data: Doc): Record<string, Value> {
  return Object.fromEntries(Object.entries(data).map(([key, value]) => [key, encode(value)]));
}

function encode(value: unknown): Value {
  if (value instanceof Date) return { timestampValue: value.toISOString() };
  switch (typeof value) {
    case "string":
      return { stringValue: value };
    case "boolean":
      return { booleanValue: value };
    case "number":
      return Number.isInteger(value) ? { integerValue: String(value) } : { doubleValue: value };
    default:
      return { nullValue: null };
  }
}

function decodeFields(fields: Record<string, Value> = {}): Doc {
  return Object.fromEntries(Object.entries(fields).map(([key, value]) => [key, decode(value)]));
}

function decode(value: Value): unknown {
  if ("arrayValue" in value) return ((value.arrayValue as { values?: Value[] }).values ?? []).map(decode);
  if ("mapValue" in value) return decodeFields((value.mapValue as { fields?: Record<string, Value> }).fields);
  if ("integerValue" in value) return Number(value.integerValue);
  // stringValue, booleanValue, doubleValue, timestampValue, nullValue, ...
  return Object.values(value)[0];
}
