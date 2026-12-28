import { createRemoteJWKSet, jwtVerify } from 'jose';
import { readDriveRevision } from './drive-reader.js';
import { listPublications, publishView, readSharedView, revokePublication, updatePublication } from './publications.js';

const googleKeys = createRemoteJWKSet(new URL('https://www.googleapis.com/oauth2/v3/certs'));
const id = /^[A-Za-z0-9_-]{1,128}$/;
const checksum = /^[0-9a-f]{64}$/;

export async function verifyGoogleIdentity(token, audience, keys = googleKeys) {
  const { payload } = await jwtVerify(token, keys, {
    audience,
    issuer: ['https://accounts.google.com', 'accounts.google.com'],
    algorithms: ['RS256'],
    requiredClaims: ['sub', 'exp'],
  });
  if (typeof payload.sub !== 'string' || !id.test(payload.sub)
      || (payload.azp !== undefined && payload.azp !== audience)) {
    throw new Error('Invalid Google identity');
  }
  const name = typeof payload.name === 'string' ? payload.name.trim().slice(0, 160) : '';
  return { subject: payload.sub, name };
}

const json = (value, status = 200) => Response.json(value, {
  status,
  headers: { 'Cache-Control': 'private, no-store', 'X-Content-Type-Options': 'nosniff' },
});

class RequestError extends Error {
  constructor(status, code) {
    super(code);
    this.status = status;
  }
}

async function requestBody(request) {
  if (request.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase() !== 'application/json') {
    throw new RequestError(415, 'json_required');
  }
  if (!request.body) {
    throw new RequestError(400, 'invalid_json');
  }
  const reader = request.body.getReader();
  const data = new Uint8Array(4096);
  let size = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      if (size + value.byteLength > data.length) {
        await reader.cancel();
        throw new RequestError(413, 'request_too_large');
      }
      data.set(value, size);
      size += value.byteLength;
    }
    const value = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(data.subarray(0, size)));
    if (value && typeof value === 'object' && !Array.isArray(value)) return value;
  } catch (error) {
    if (error instanceof RequestError) throw error;
  } finally {
    reader.releaseLock();
  }
  throw new RequestError(400, 'invalid_json');
}

function validId(value) {
  return typeof value === 'string' && id.test(value);
}

function readRevision(body) {
  if (!validId(body.driveFileId) || !validId(body.driveFolderId)
      || typeof body.sha256 !== 'string' || !checksum.test(body.sha256)) {
    throw new RequestError(400, 'invalid_revision');
  }
  const timestamp = typeof body.driveModifiedAt === 'string' ? Date.parse(body.driveModifiedAt) : NaN;
  const driveModifiedAt = Number.isFinite(timestamp) ? new Date(timestamp).toISOString() : null;
  const driveModifiedBy = typeof body.driveModifiedBy === 'string'
    ? body.driveModifiedBy.trim().slice(0, 160) || null : null;
  return { ...body, driveModifiedAt, driveModifiedBy };
}

async function listFestivals(db, subject, planId = null) {
  const { results } = await db.prepare(`
    SELECT f.id AS festivalId, f.name AS festivalName, f.drive_folder_id AS driveFolderId, m.role,
           p.id AS planId, p.name AS planName, r.drive_file_id AS driveFileId, r.sha256,
           r.drive_modified_at AS driveModifiedAt, r.drive_modified_by AS driveModifiedBy
      FROM festival_members m JOIN festivals f ON f.id = m.festival_id
      LEFT JOIN plans p ON p.festival_id = f.id
      LEFT JOIN catalog_active_heads h ON h.plan_id = p.id
      LEFT JOIN plan_revisions r ON r.plan_id = h.plan_id AND r.drive_file_id = h.drive_file_id
     WHERE m.google_subject = ? ${planId === null ? '' : 'AND p.id = ?'}
     ORDER BY f.name, f.id, p.name, p.id, r.drive_file_id
  `).bind(...(planId === null ? [subject] : [subject, planId])).all();
  const festivals = new Map();
  for (const row of results) {
    if (!festivals.has(row.festivalId)) {
      festivals.set(row.festivalId, { id: row.festivalId, name: row.festivalName,
        driveFolderId: row.driveFolderId, role: row.role, plans: new Map() });
    }
    if (row.planId === null) continue;
    const plans = festivals.get(row.festivalId).plans;
    if (!plans.has(row.planId)) {
      plans.set(row.planId, { id: row.planId, name: row.planName, revisions: [] });
    }
    if (row.driveFileId !== null) {
      plans.get(row.planId).revisions.push({ driveFileId: row.driveFileId, sha256: row.sha256,
        driveModifiedAt: row.driveModifiedAt, driveModifiedBy: row.driveModifiedBy });
    }
  }
  return {
    subject,
    festivals: [...festivals.values()].map(festival => ({
      ...festival,
      plans: [...festival.plans.values()].map(plan => ({
        ...plan,
        status: plan.revisions.length === 1 ? 'current' : 'conflict',
      })),
    })),
  };
}

async function listWebFestivals(db, subject) {
  const { festivals } = await listFestivals(db, subject);
  return {
    festivals: festivals.map(({ id, name, role, plans }) => ({
      id, name, role,
      plans: plans.map(({ id, name, status, revisions }) => ({
        id, name, status,
        revisions: revisions.map(({ driveModifiedAt, driveModifiedBy }) => ({
          driveModifiedAt, driveModifiedBy,
        })),
      })),
    })),
  };
}

async function editorFolder(db, festivalId, subject) {
  const festival = await db.prepare(`
    SELECT f.drive_folder_id AS driveFolderId
      FROM festivals f JOIN festival_members m ON m.festival_id = f.id
     WHERE f.id = ? AND m.google_subject = ? AND m.role = 'editor'
  `).bind(festivalId, subject).first();
  if (!festival) throw new RequestError(404, 'festival_unavailable');
  return festival.driveFolderId;
}

async function revisionHistory(db, subject, festivalId, planId) {
  const { results } = await db.prepare(`
    WITH history AS (
      SELECT r.rowid AS position, r.drive_file_id AS driveFileId, r.base_file_id AS baseFileId, r.sha256,
             r.recorded_at AS recordedAt, r.recorded_by_name AS recordedBy,
             r.drive_modified_at AS driveModifiedAt, r.drive_modified_by AS driveModifiedBy,
             EXISTS (SELECT 1 FROM catalog_active_heads h
                       WHERE h.plan_id = r.plan_id AND h.drive_file_id = r.drive_file_id) AS head
        FROM plans p JOIN festival_members m ON m.festival_id = p.festival_id
        JOIN plan_revisions r ON r.plan_id = p.id
       WHERE p.id = ? AND p.festival_id = ? AND m.google_subject = ?
    )
    SELECT driveFileId, baseFileId, sha256, recordedAt, recordedBy, driveModifiedAt, driveModifiedBy, head,
           head AND SUM(head) OVER () > 1 AS conflict
      FROM history
     ORDER BY position DESC
     LIMIT 5
  `).bind(planId, festivalId, subject).all();
  if (!results.length) throw new RequestError(404, 'plan_unavailable');
  return json({ revisions: results.map(row => ({ ...row, head: Boolean(row.head), conflict: Boolean(row.conflict) })) });
}

async function registerPlan(db, { subject, name: recordedBy }, festivalId, planId, request) {
  const configuredFolder = await editorFolder(db, festivalId, subject);
  const body = readRevision(await requestBody(request));
  const name = typeof body.name === 'string' ? body.name.trim() : '';
  if (!name || name.length > 160) throw new RequestError(400, 'invalid_plan_name');
  if (body.driveFolderId !== configuredFolder) throw new RequestError(409, 'wrong_drive_folder');

  // The plan and its origin are created together. A file ID can back only one catalogue plan.
  await db.batch([
    db.prepare(`
      INSERT OR IGNORE INTO plans (id, festival_id, name)
      SELECT ?, ?, ? WHERE NOT EXISTS (
        SELECT 1 FROM plan_revisions WHERE drive_file_id = ?
      )
    `).bind(planId, festivalId, name, body.driveFileId),
    db.prepare(`
      INSERT OR IGNORE INTO plan_revisions (plan_id, drive_file_id, base_file_id, sha256, recorded_at, recorded_by_name,
                                           drive_modified_at, drive_modified_by)
      SELECT p.id, ?, NULL, ?, ?, ?, ?, ? FROM plans p
       WHERE p.id = ? AND p.festival_id = ? AND p.name = ?
         AND NOT EXISTS (SELECT 1 FROM plan_revisions WHERE plan_id = p.id)
    `).bind(body.driveFileId, body.sha256, new Date().toISOString(), recordedBy || null,
      body.driveModifiedAt, body.driveModifiedBy, planId, festivalId, name),
  ]);
  const saved = await db.prepare(`
    SELECT r.drive_file_id AS driveFileId, r.sha256
      FROM plan_revisions r JOIN plans p ON p.id = r.plan_id
     WHERE p.id = ? AND p.festival_id = ? AND p.name = ? AND r.base_file_id IS NULL
  `).bind(planId, festivalId, name).first();
  if (saved?.driveFileId !== body.driveFileId || saved?.sha256 !== body.sha256) {
    throw new RequestError(409, 'plan_id_conflict');
  }
  return json({ id: planId });
}

async function appendRevision(db, { subject, name: recordedBy }, festivalId, planId, request) {
  const configuredFolder = await editorFolder(db, festivalId, subject);
  const body = readRevision(await requestBody(request));
  if (!validId(body.baseFileId) || body.baseFileId === body.driveFileId) {
    throw new RequestError(400, 'invalid_base_revision');
  }
  if (body.driveFolderId !== configuredFolder) throw new RequestError(409, 'wrong_drive_folder');
  await db.prepare(`
    INSERT OR IGNORE INTO plan_revisions (plan_id, drive_file_id, base_file_id, sha256, recorded_at, recorded_by_name,
                                         drive_modified_at, drive_modified_by)
    SELECT p.id, ?, b.drive_file_id, ?, ?, ?, ?, ?
      FROM plans p JOIN plan_revisions b ON b.plan_id = p.id
     WHERE p.id = ? AND p.festival_id = ? AND b.drive_file_id = ?
  `).bind(body.driveFileId, body.sha256, new Date().toISOString(), recordedBy || null,
    body.driveModifiedAt, body.driveModifiedBy, planId, festivalId, body.baseFileId).run();
  const saved = await db.prepare(`
    SELECT r.base_file_id AS baseFileId, r.sha256,
           (SELECT COUNT(*) FROM catalog_active_heads h WHERE h.plan_id = p.id) AS activeCount
      FROM plan_revisions r JOIN plans p ON p.id = r.plan_id
     WHERE p.id = ? AND p.festival_id = ? AND r.drive_file_id = ?
  `).bind(planId, festivalId, body.driveFileId).first();
  if (saved?.baseFileId !== body.baseFileId || saved?.sha256 !== body.sha256) {
    throw new RequestError(409, 'revision_conflict');
  }
  return json({ driveFileId: body.driveFileId, conflict: saved.activeCount > 1 });
}

async function resolveConflict(db, subject, festivalId, planId, request) {
  await editorFolder(db, festivalId, subject);
  const body = await requestBody(request);
  const { chosenFileId, expectedHeads } = body;
  if (!Array.isArray(expectedHeads) || expectedHeads.length < 2 || expectedHeads.length > 64
      || !expectedHeads.every(validId) || new Set(expectedHeads).size !== expectedHeads.length
      || !expectedHeads.includes(chosenFileId)) {
    throw new RequestError(400, 'invalid_resolution');
  }

  // Compare the full set and record the losing heads in one atomic statement.
  const result = await db.prepare(`
    WITH active AS MATERIALIZED (
      SELECT h.drive_file_id
        FROM catalog_active_heads h JOIN plans p ON p.id = h.plan_id
       WHERE p.id = ? AND p.festival_id = ?
    ), expected AS (SELECT value AS drive_file_id FROM json_each(?))
    INSERT INTO plan_retired_heads (plan_id, retired_file_id, chosen_file_id, resolved_at)
    SELECT ?, active.drive_file_id, ?, ? FROM active
     WHERE active.drive_file_id <> ?
       AND (SELECT COUNT(*) FROM active) = (SELECT COUNT(*) FROM expected)
       AND NOT EXISTS (SELECT drive_file_id FROM active EXCEPT SELECT drive_file_id FROM expected)
       AND EXISTS (SELECT 1 FROM festival_members
                    WHERE festival_id = ? AND google_subject = ? AND role = 'editor')
  `).bind(planId, festivalId, JSON.stringify(expectedHeads), planId, chosenFileId,
    new Date().toISOString(), chosenFileId, festivalId, subject).run();
  if ((result.meta?.changes ?? result.changes) !== expectedHeads.length - 1) {
    throw new RequestError(409, 'heads_changed');
  }
  return json({ driveFileId: chosenFileId });
}

export function createCatalog(verifyIdentity = verifyGoogleIdentity, driveFetch = fetch) {
  return {
    async fetch(request, env) {
      const path = new URL(request.url).pathname;
      const share = path.match(/^\/share\/([a-f0-9-]{36})$/);
      if (request.method === 'GET' && share) {
        try {
          return await readSharedView(request, env, share[1]);
        } catch {
          return json({ error: 'publication_unavailable' }, 503);
        }
      }
      const publication = request.method === 'POST' && path.match(/^\/v1\/festivals\/([A-Za-z0-9_-]{1,128})\/publications$/);
      const publications = request.method === 'GET' && path === '/v1/publications';
      const update = request.method === 'PUT' && path.match(/^\/v1\/publications\/([a-f0-9-]{36})$/);
      const revoke = request.method === 'POST' && path.match(/^\/v1\/publications\/([a-f0-9-]{36})\/revoke$/);
      if (request.method === 'GET' && path === '/v1/team/config') {
        return json({ clientId: env.GOOGLE_WEB_CLIENT_ID || null });
      }
      const match = path.match(/^\/v1\/festivals\/([A-Za-z0-9_-]{1,128})\/plans\/([A-Za-z0-9_-]{1,128})(\/revisions|\/resolve)?$/);
      const list = request.method === 'GET' && path === '/v1/festivals';
      const content = ['GET', 'HEAD'].includes(request.method)
        && path.match(/^\/v1\/plans\/([A-Za-z0-9_-]{1,128})\/revisions\/([A-Za-z0-9_-]{1,128})\/content$/);
      const webList = request.method === 'GET' && path === '/v1/team/festivals';
      const history = request.method === 'GET' && match?.[3] === '/revisions';
      const resolve = request.method === 'POST' && match?.[3] === '/resolve';
      const write = request.method === 'PUT' && match && match[3] !== '/resolve';
      if (!list && !webList && !history && !resolve && !write && !publication && !publications && !update && !revoke && !content) {
        return json({ error: 'not_found' }, 404);
      }
      const token = request.headers.get('Authorization')?.match(/^Bearer ([\w.-]{1,4096})$/)?.[1];
      if (!token) return json({ error: 'sign_in_required' }, 401);
      const audience = webList ? env.GOOGLE_WEB_CLIENT_ID : env.GOOGLE_CLIENT_ID;
      if (!audience || !env.CATALOG) return json({ error: 'catalog_unavailable' }, 503);
      let identity;
      try {
        identity = await verifyIdentity(token, audience);
      } catch {
        return json({ error: 'invalid_identity' }, 401);
      }
      try {
        if (content) return await readDriveRevision(env, identity.subject, content[1], content[2], request.method, driveFetch);
        if (list) {
          const planId = new URL(request.url).searchParams.get('planId');
          if (planId !== null && !validId(planId)) return json({ error: 'invalid_plan_id' }, 400);
          const listing = await listFestivals(env.CATALOG, identity.subject, planId);
          for (const festival of listing.festivals) {
            if (festival.driveFolderId === env.DRIVE_READER_FOLDER_ID) festival.serviceRead = true;
          }
          return json(listing);
        }
        if (webList) return json(await listWebFestivals(env.CATALOG, identity.subject));
        if (publications) return await listPublications(env.CATALOG, identity.subject);
        if (update) return await updatePublication(request, env, update[1], identity);
        if (revoke) return await revokePublication(env.CATALOG, identity.subject, revoke[1]);
        if (publication) {
          await editorFolder(env.CATALOG, publication[1], identity.subject);
          return await publishView(request, env, publication[1], identity);
        }
        const [, festivalId, planId, revision] = match;
        if (history) return await revisionHistory(env.CATALOG, identity.subject, festivalId, planId);
        if (resolve) return await resolveConflict(env.CATALOG, identity.subject, festivalId, planId, request);
        return revision
          ? await appendRevision(env.CATALOG, identity, festivalId, planId, request)
          : await registerPlan(env.CATALOG, identity, festivalId, planId, request);
      } catch (error) {
        if (error instanceof RequestError) return json({ error: error.message }, error.status);
        return json({ error: 'catalog_unavailable' }, 503);
      }
    },
  };
}

export default createCatalog();
