const maxBytes = 12 * 1024 * 1024;
const types = new Set(['Telgid', 'Kujundid', 'Alad', 'Jooned', 'Aiad', 'Märgid']);
const text = value => typeof value === 'string' && value.length <= 2048;
const number = value => Number.isFinite(value) && Math.abs(value) <= 1e8;
const dimension = value => Number.isInteger(value) && value >= 0 && value <= 16000;
const color = value => typeof value === 'string' && /^#[a-f\d]{3,8}$/i.test(value);
const point = value => Array.isArray(value) && value.length === 2 && value.every(number);
const list = (value, check, limit = 5000) => Array.isArray(value) && value.length <= limit && value.every(check);
const record = (value, fields) => value !== null && typeof value === 'object' && !Array.isArray(value)
  && Object.keys(value).every(key => Object.hasOwn(fields, key) && fields[key](value[key]));
const boolean = value => typeof value === 'boolean';
const type = value => types.has(value);
const label = value => record(value, { x: number, y: number, dx: number, dy: number, fontSize: number, visible: boolean });

const objectFields = {
  id: text, name: text, type, x: number, y: number, rotation: number, opacity: number, visible: boolean,
  shape: value => ['rect', 'circle', 'marker', 'polygon', 'polyline'].includes(value),
  width: number, height: number, color, anchor: text, preset: text, widthMeters: number, heightMeters: number,
  points: value => list(value, point), strokeWidth: number, lengthMeters: number,
  segments: value => Number.isInteger(value) && value >= 0 && value <= 3000,
  adaptive: boolean, symbol: text, label,
};
const entryFields = {
  id: text, name: text, type, visible: boolean, widthMeters: number, heightMeters: number, lengthMeters: number,
  segments: number, parts: number, typeName: text, memberIds: value => list(value, text),
  colors: value => list(value, color), icon: value => list(value, stroke => list(stroke, number, 64), 32),
};

function validPlan(plan) {
  if (!record(plan, {
    schemaVersion: value => value === 1,
    profile: value => value === 'PERMIT',
    name: text,
    exportedAt: value => text(value) && Number.isFinite(Date.parse(value)),
    pixelsPerMeter: value => number(value) && value > 0,
    map: value => record(value, { src: path => path === '' || path === 'map.png', width: dimension, height: dimension }),
    objects: value => list(value, object => record(object, objectFields) && object.visible === true
      && typeof object.id === 'string' && text(object.name) && type(object.type) && typeof object.shape === 'string'
      && number(object.x) && number(object.y) && color(object.color)
      && (!['polygon', 'polyline'].includes(object.shape) || object.points?.length > 0)),
    entries: value => list(value, entry => record(entry, entryFields)
      && typeof entry.id === 'string' && text(entry.name) && type(entry.type) && entry.memberIds?.length > 0),
  })) return false;
  if (plan.schemaVersion !== 1 || plan.profile !== 'PERMIT' || !text(plan.name) || !plan.exportedAt
    || !plan.pixelsPerMeter || !plan.map || !Array.isArray(plan.objects) || !Array.isArray(plan.entries)) return false;
  const ids = new Set(plan.objects.map(object => object.id));
  return ids.size === plan.objects.length && plan.entries.every(entry => ids.has(entry.id)
    && entry.memberIds.every(id => ids.has(id)));
}

function validMap(map, png) {
  if (map.src === '') return png === '' && map.width === 0 && map.height === 0;
  if (map.src !== 'map.png' || typeof png !== 'string' || png.length < 60 || png.length % 4
    || !/^[A-Za-z0-9+/]+={0,2}$/.test(png) || !map.width || !map.height
    || map.width * map.height > 64_000_000) return false;
  const header = atob(png.substring(0, 32));
  if (!header.startsWith('\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR')) return false;
  const bytes = new DataView(Uint8Array.from(header, byte => byte.charCodeAt(0)).buffer);
  return bytes.getUint32(16) === map.width && bytes.getUint32(20) === map.height;
}

async function readUpload(request) {
  if (request.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase() !== 'application/json' || !request.body) {
    return { error: 'invalid_publication', status: 400 };
  }
  if (Number(request.headers.get('Content-Length')) > maxBytes) return { error: 'publication_too_large', status: 413 };
  const reader = request.body.getReader();
  const chunks = [];
  let size = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > maxBytes) {
        await reader.cancel();
        return { error: 'publication_too_large', status: 413 };
      }
      chunks.push(value);
    }
    const body = JSON.parse(await new Blob(chunks).text());
    if (record(body, { plan: validPlan, mapPng: value => typeof value === 'string' })
      && body.plan && validMap(body.plan.map, body.mapPng)) return { body };
  } catch {
    // Malformed input is rejected before anything is written.
  } finally {
    reader.releaseLock();
  }
  return { error: 'invalid_publication', status: 400 };
}

const json = (body, status = 200) => Response.json(body, { status, headers: { 'Cache-Control': 'no-store' } });

async function prepareSnapshot(request, env) {
  if (!env.PUBLICATIONS || !env.ASSETS) return json({ error: 'publication_unavailable' }, 503);
  const template = await env.ASSETS.fetch(new URL('/viewer/v1.txt', request.url));
  if (!template.ok) return json({ error: 'publication_unavailable' }, 503);
  await template.body?.cancel();
  const upload = await readUpload(request);
  if (upload.error) return json({ error: upload.error }, upload.status);
  return upload.body;
}

export async function publishView(request, env, festivalId, identity) {
  const snapshot = await prepareSnapshot(request, env);
  if (snapshot instanceof Response) return snapshot;
  const id = crypto.randomUUID();
  // Keep managed snapshots separate from legacy links without festival metadata.
  await env.PUBLICATIONS.put('v2/' + id, JSON.stringify(snapshot));
  await env.CATALOG.prepare(`
    INSERT INTO publications (id, festival_id, plan_name, published_at, published_by)
    VALUES (?, ?, ?, ?, ?)
  `).bind(id, festivalId, snapshot.plan.name, new Date().toISOString(), identity.name).run();
  return json({ id });
}

export async function updatePublication(request, env, id, identity) {
  const current = await env.CATALOG.prepare(`
    SELECT COALESCE(p.revision_id, p.id) AS revisionId
      FROM publications p JOIN festival_members m ON m.festival_id = p.festival_id
     WHERE p.id = ? AND p.revoked_at IS NULL AND m.google_subject = ? AND m.role = 'editor'
  `).bind(id, identity.subject).first();
  if (!current) return json({ error: 'not_found' }, 404);
  const expected = request.headers.get('If-Match')?.match(/^"([a-f0-9-]{36}|[a-f0-9]{64})"$/)?.[1];
  if (!expected) return json({ error: 'revision_required' }, 428);
  const snapshot = await prepareSnapshot(request, env);
  if (snapshot instanceof Response) return snapshot;

  // An identical retry of the same edit addresses the same private snapshot.
  const data = JSON.stringify(snapshot);
  const input = new TextEncoder().encode(JSON.stringify([id, expected, identity.subject]) + data);
  const digest = await crypto.subtle.digest('SHA-256', input);
  const revisionId = Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('');
  const conflict = () => json({ error: 'publication_changed' }, 409);
  if (current.revisionId === revisionId) return json({ id, revisionId });
  if (current.revisionId !== expected) return conflict();

  // Upload first. Switch the public link only if its version and permissions still match.
  await env.PUBLICATIONS.put('v2/' + revisionId, data);
  const result = await env.CATALOG.prepare(`
    UPDATE publications SET revision_id = ?, plan_name = ?, updated_at = ?, updated_by = ?
     WHERE id = ? AND revoked_at IS NULL AND COALESCE(revision_id, id) IN (?, ?)
       AND EXISTS (SELECT 1 FROM festival_members WHERE festival_id = publications.festival_id
                   AND google_subject = ? AND role = 'editor')
  `).bind(revisionId, snapshot.plan.name, new Date().toISOString(), identity.name,
    id, expected, revisionId, identity.subject).run();
  if (!(result.meta?.changes ?? result.changes)) return conflict();
  return json({ id, revisionId });
}

export async function listPublications(db, subject) {
  const { results } = await db.prepare(`
    SELECT p.id, f.name AS festivalName, p.plan_name AS planName, p.published_at AS publishedAt,
           p.published_by AS publishedBy, p.revoked_at AS revokedAt,
           COALESCE(p.revision_id, p.id) AS revisionId, p.updated_at AS updatedAt, p.updated_by AS updatedBy
      FROM publications p JOIN festivals f ON f.id = p.festival_id
      JOIN festival_members m ON m.festival_id = p.festival_id
     WHERE m.google_subject = ? AND m.role = 'editor'
     ORDER BY COALESCE(p.updated_at, p.published_at) DESC, p.id
  `).bind(subject).all();
  return json({ publications: results });
}

export async function revokePublication(db, subject, id) {
  const result = await db.prepare(`
    UPDATE publications SET revoked_at = COALESCE(revoked_at, ?)
     WHERE id = ? AND EXISTS (
       SELECT 1 FROM festival_members WHERE festival_id = publications.festival_id
         AND google_subject = ? AND role = 'editor')
  `).bind(new Date().toISOString(), id, subject).run();
  if (!(result.meta?.changes ?? result.changes)) return json({ error: 'not_found' }, 404);
  return json({ id });
}

export async function readSharedView(request, env, id) {
  const publication = await env.CATALOG.prepare(
    'SELECT revoked_at, COALESCE(revision_id, id) AS revisionId FROM publications WHERE id = ?'
  ).bind(id).first();
  if (publication?.revoked_at) return json({ error: 'not_found' }, 404);
  if (!env.PUBLICATIONS || !env.ASSETS) return json({ error: 'publication_unavailable' }, 503);
  const view = await env.PUBLICATIONS.get(publication ? 'v2/' + publication.revisionId : 'v1/' + id);
  if (!view) return json({ error: 'not_found' }, 404);
  const { plan, mapPng } = await view.json();
  const template = await env.ASSETS.fetch(new URL('/viewer/v1.txt', request.url));
  if (!template.ok) return json({ error: 'publication_unavailable' }, 503);
  const escaped = JSON.stringify(plan).replaceAll('<', '\\u003c').replaceAll('>', '\\u003e').replaceAll('&', '\\u0026');
  const html = (await template.text()).replace(/__PLAN_DATA__|__MAP_DATA__/g,
    placeholder => placeholder === '__PLAN_DATA__' ? escaped : mapPng ? 'data:image/png;base64,' + mapPng : '');
  return new Response(html, { headers: {
    'Content-Type': 'text/html; charset=utf-8',
    'Cache-Control': 'no-store',
    'Referrer-Policy': 'no-referrer',
    'X-Content-Type-Options': 'nosniff',
    'X-Robots-Tag': 'noindex, nofollow',
    'Content-Security-Policy': "default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; frame-ancestors 'none'",
  } });
}
