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

  /** Reads several documents with one request; missing documents are null. */
  async getAll(paths: string[]): Promise<(Doc | null)[]> {
    const names = paths.map((path) => `${this.root}/${path}`);
    const results = await this.request<{ found?: { name: string; fields?: Record<string, Value> } }[]>(
      "POST",
      ":batchGet",
      { documents: names },
    );
    const found = new Map(results.flatMap((r) => (r.found ? [[r.found.name, decodeFields(r.found.fields)]] : [])));
    return names.map((name) => found.get(name) ?? null);
  }

  /** Creates or replaces the document at [path]. */
  async set(path: string, data: Doc): Promise<void> {
    await this.request("PATCH", `/${path}`, { fields: encodeFields(data) });
  }

  /** Removes [values] from the array [field] of the document at [path]. */
  async removeFromArray(path: string, field: string, values: string[]): Promise<void> {
    await this.request("POST", ":commit", {
      writes: [
        {
          transform: {
            document: `${this.root}/${path}`,
            fieldTransforms: [{ fieldPath: field, removeAllFromArray: { values: values.map(encode) } }],
          },
        },
      ],
    });
  }

  private async request<T>(method: string, suffix: string, body: unknown): Promise<T> {
    const response = await fetch(this.url + suffix, {
      method,
      headers: { authorization: `Bearer ${this.token}`, "content-type": "application/json" },
      body: JSON.stringify(body),
    });
    if (!response.ok) throw new Error(`Firestore ${method} ${suffix} failed: ${response.status}`);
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
