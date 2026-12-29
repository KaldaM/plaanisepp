import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { test } from 'node:test';
import { SignJWT, generateKeyPair } from 'jose';
import { createCatalog, verifyGoogleIdentity } from '../src/catalog.js';

const migration = ['0001_catalog.sql', '0002_revision_history.sql', '0003_drive_revision_details.sql',
  '0004_resolve_revision_conflicts.sql', '0005_publications.sql', '0006_publication_revisions.sql']
  .map(name => readFileSync(new URL('../migrations/' + name, import.meta.url), 'utf8')).join('\n');
const fixtureHash = 'a'.repeat(64);
const audience = 'test-client';
const webAudience = 'test-web-client';
const festivalPath = '/v1/festivals/test-festival/plans/test-plan';
const otherPath = '/v1/festivals/other-festival/plans/other-plan';
const base = { name: 'Pilvekatse', driveFileId: 'base-file', driveFolderId: 'test-folder', sha256: fixtureHash };
const left = { driveFileId: 'left-file', baseFileId: 'base-file', driveFolderId: 'test-folder', sha256: 'b'.repeat(64) };

function fixture(t, verifyIdentity = async token => ({ subject: token, name: token === 'editor-a' ? 'Korraldaja A' : '' }),
                 bindings = {}, driveFetch = fetch) {
  const sqlite = new DatabaseSync(':memory:');
  sqlite.exec(migration);
  sqlite.exec(`
    INSERT INTO festivals VALUES ('test-festival', 'Testfestival 2026', 'test-folder'),
                                 ('other-festival', 'Other festival', 'other-folder');
    INSERT INTO festival_members VALUES ('test-festival', 'editor-a', 'editor'),
                                        ('test-festival', 'editor-b', 'editor'),
                                        ('test-festival', 'reader', 'reader'),
                                        ('other-festival', 'editor-a', 'editor');
  `);
  t.after(() => sqlite.close());
  const env = {
    ...bindings,
    GOOGLE_CLIENT_ID: audience,
    GOOGLE_WEB_CLIENT_ID: webAudience,
    CATALOG: {
      prepare(sql) {
        const statement = sqlite.prepare(sql);
        return { bind: (...args) => ({
          run: () => statement.run(...args),
          all: () => ({ results: statement.all(...args) }),
          first: () => statement.get(...args) ?? null,
        }) };
      },
      batch(statements) {
        sqlite.exec('BEGIN');
        try {
          const results = statements.map(statement => statement.run());
          sqlite.exec('COMMIT');
          return results;
        } catch (error) {
          sqlite.exec('ROLLBACK');
          throw error;
        }
      },
    },
  };
  const app = createCatalog(verifyIdentity, driveFetch);
  return (path, user, body, method = body === undefined ? 'GET' : 'PUT', headers = {}) => app.fetch(new Request('https://catalog.example' + path, {
    method,
    headers: {
      ...headers,
      ...(user ? { Authorization: 'Bearer ' + user } : {}),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  }), env);
}

test('a team member can read only a registered revision in the configured Drive folder', async t => {
  const info = {
    parents: ['test-folder'], name: 'Pilvekatse3.pplan', trashed: false, size: '4',
    sha256Checksum: fixtureHash, capabilities: { canDownload: true },
  };
  const calls = [];
  const getDrive = async (url, options) => {
    assert.equal(options.headers.Authorization, 'Bearer test-reader-token');
    assert.equal(options.redirect, 'manual');
    assert.equal(new URL(url).pathname, '/drive/v3/files/base-file');
    calls.push(url);
    return url.includes('alt=media') ? new Response('plan') : Response.json(info);
  };
  const request = fixture(t, undefined, {
    DRIVE_READER_FOLDER_ID: 'test-folder', DRIVE_READER_TOKEN: 'test-reader-token',
  }, getDrive);
  const path = '/v1/plans/test-plan/revisions/base-file/content';
  await request(festivalPath, 'editor-a', base);
  await request(otherPath, 'editor-a', { ...base, driveFolderId: 'other-folder', driveFileId: 'other-file' });
  assert.equal((await request(path, null)).status, 401);
  assert.equal((await request(path, 'outsider')).status, 404);
  assert.equal((await request('/v1/plans/other-plan/revisions/other-file/content', 'editor-a')).status, 404);
  assert.equal((await request('/v1/plans/other-plan/revisions/base-file/content', 'editor-a')).status, 404);
  assert.equal((await request('/v1/plans/test-plan/revisions/unregistered/content', 'editor-a')).status, 404);
  assert.equal(calls.length, 0);
  const listing = await (await request('/v1/festivals', 'reader')).json();
  assert.equal(listing.festivals[0].serviceRead, true);
  const check = await request(path, 'editor-b', undefined, 'HEAD');
  assert.equal(check.status, 200);
  assert.equal(check.headers.get('X-Plan-SHA256'), fixtureHash);
  assert.equal(check.headers.get('X-Plan-Folder'), 'test-folder');
  assert.equal(calls.length, 1);
  const download = await request(path, 'reader');
  assert.equal(download.status, 200);
  assert.equal(download.headers.get('Cache-Control'), 'private, no-store');
  assert.equal(await download.text(), 'plan');
  assert.equal(calls.length, 3);
  for (const change of [{ parents: ['elsewhere'] }, { trashed: true }, { sha256Checksum: left.sha256 },
    { name: 'test.txt' }, { capabilities: { canDownload: false } }, { size: '120000000' }]) {
    const original = { ...info };
    Object.assign(info, change);
    assert.equal((await request(path, 'editor-b')).status, change.size ? 413 : 409);
    Object.assign(info, original);
  }
  assert.equal(calls.filter(url => url.includes('alt=media')).length, 1);
});

test('both editors can read a new revision with the Worker identity after membership checks', async t => {
  const provider = '//iam.googleapis.com/projects/123/locations/global/workloadIdentityPools/team/providers/cloudflare';
  let assertions = 0;
  const calls = [];
  const request = fixture(t, undefined, {
    DRIVE_READER_FOLDER_ID: 'test-folder', DRIVE_READER_ACCOUNT: 'viewer@example.com',
    DRIVE_READER_PROVIDER: provider, DRIVE_READER_OIDC: { getToken: async () => 'worker-' + ++assertions },
  }, async (url, options) => {
    calls.push(url);
    assert.equal(options.redirect, 'manual');
    if (url === 'https://sts.googleapis.com/v1/token') {
      const body = JSON.parse(options.body);
      assert.equal(body.audience, provider);
      assert.equal(body.subjectToken, 'worker-' + assertions);
      assert.equal(options.headers.Authorization, undefined);
      return Response.json({ access_token: 'federated' });
    }
    if (url === 'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/viewer%40example.com:generateAccessToken') {
      assert.equal(options.headers.Authorization, 'Bearer federated');
      assert.deepEqual(JSON.parse(options.body).scope, ['https://www.googleapis.com/auth/drive.readonly']);
      return Response.json({ accessToken: 'viewer' });
    }
    assert.equal(options.headers.Authorization, 'Bearer viewer');
    assert.equal(new URL(url).pathname, '/drive/v3/files/left-file');
    if (url.includes('alt=media')) return new Response('plan');
    return Response.json({ parents: ['test-folder'], name: 'new.pplan', trashed: false, size: '4',
      sha256Checksum: left.sha256, capabilities: { canDownload: true } });
  });
  await request(festivalPath, 'editor-a', base);
  assert.equal((await request(festivalPath + '/revisions', 'editor-a', left)).status, 200);
  const path = '/v1/plans/test-plan/revisions/left-file/content';
  assert.equal((await request(path, 'outsider')).status, 404);
  assert.equal(assertions, 0);
  for (const user of ['editor-a', 'editor-b']) {
    const response = await request(path, user);
    assert.equal(await response.text(), 'plan');
    assert.equal(response.headers.get('X-Plan-SHA256'), left.sha256);
  }
  assert.equal(assertions, 2);
  assert.equal(calls.length, 8);
});

test('failed Worker token exchange stops before Drive and keeps credentials private', async t => {
  for (const failedStep of [1, 2]) {
    let calls = 0;
    const request = fixture(t, undefined, {
      DRIVE_READER_FOLDER_ID: 'test-folder', DRIVE_READER_ACCOUNT: 'viewer@example.com',
      DRIVE_READER_PROVIDER: '//iam.googleapis.com/projects/123', DRIVE_READER_OIDC: { getToken: () => 'worker' },
    }, async () => ++calls === failedStep
      ? new Response('private details', { status: 403 }) : Response.json({ access_token: 'federated' }));
    await request(festivalPath, 'editor-a', base);
    const response = await request('/v1/plans/test-plan/revisions/base-file/content', 'editor-b');
    assert.equal(response.status, 503);
    assert.equal(await response.text(), '');
    assert.equal(calls, failedStep);
  }
});

test('an expired service credential fails without revealing it or asking for a user file grant', async t => {
  const request = fixture(t, undefined, {
    DRIVE_READER_FOLDER_ID: 'test-folder', DRIVE_READER_TOKEN: 'expired-token',
  }, async () => new Response('expired-token', { status: 401 }));
  await request(festivalPath, 'editor-a', base);
  const response = await request('/v1/plans/test-plan/revisions/base-file/content', 'editor-b');
  assert.equal(response.status, 503);
  assert.equal(await response.text(), '');
});

test('only editors can publish a PERMIT snapshot and anyone with its link can view it', async t => {
  const stored = new Map();
  const request = fixture(t, undefined, {
    PUBLICATIONS: {
      put: (key, value) => stored.set(key, value),
      get: key => stored.has(key) ? { json: async () => JSON.parse(stored.get(key)) } : null,
    },
    ASSETS: { fetch: async () => new Response(
      '<script type="application/json">__PLAN_DATA__</script><script type="text/plain">__MAP_DATA__</script>') },
  });
  const plan = {
    schemaVersion: 1, profile: 'PERMIT', name: '</script><img src=x> __MAP_DATA__',
    exportedAt: '2026-11-30T12:00:00Z', pixelsPerMeter: 1,
    map: { src: '', width: 0, height: 0 }, objects: [], entries: [],
  };
  const upload = { plan, mapPng: '' };
  const path = '/v1/festivals/test-festival/publications';
  assert.equal((await request(path, null, upload, 'POST')).status, 401);
  assert.equal((await request(path, 'reader', upload, 'POST')).status, 404);
  assert.equal((await request(path, 'outsider', upload, 'POST')).status, 404);
  assert.equal((await request(path, 'editor-a', { ...upload, plan: { ...plan, profile: 'TECHNICIAN' } }, 'POST')).status, 400);
  assert.equal((await request(path, 'editor-a', { ...upload, plan: { ...plan, notes: 'private' } }, 'POST')).status, 400);
  const hidden = { id: 'one', name: 'Private', type: 'Telgid', shape: 'rect', visible: false };
  assert.equal((await request(path, 'editor-a', { ...upload, plan: { ...plan, objects: [hidden] } }, 'POST')).status, 400);
  assert.equal((await request(path, 'editor-a', { ...upload, mapPng: 'not-an-image' }, 'POST')).status, 400);
  assert.equal(stored.size, 0);

  const response = await request(path, 'editor-a', upload, 'POST');
  assert.equal(response.status, 200);
  const { id } = await response.json();
  const shared = await request('/share/' + id);
  assert.equal(shared.status, 200);
  assert.equal(shared.headers.get('Content-Type'), 'text/html; charset=utf-8');
  assert.equal(shared.headers.get('X-Robots-Tag'), 'noindex, nofollow');
  assert.match(shared.headers.get('Content-Security-Policy'), /default-src 'none'/);
  const html = await shared.text();
  assert.ok(html.includes('\\u003c/script\\u003e\\u003cimg src=x\\u003e __MAP_DATA__'));
  assert.ok(!html.includes('<img src=x>'));
  assert.equal((await request('/share/00000000-0000-0000-0000-000000000000')).status, 404);
});

test('a stable link switches snapshots only after an authorized and complete conditional update', async t => {
  const stored = new Map();
  let beforeWrite = () => {};
  const request = fixture(t, undefined, {
    PUBLICATIONS: {
      put: async (key, value) => {
        await beforeWrite();
        stored.set(key, value);
      },
      get: key => stored.has(key) ? { json: async () => JSON.parse(stored.get(key)) } : null,
    },
    ASSETS: { fetch: async () => new Response('__PLAN_DATA__ __MAP_DATA__') },
  });
  const snapshot = name => ({
    plan: { schemaVersion: 1, profile: 'PERMIT', name, exportedAt: '2026-11-30T12:00:00Z',
      pixelsPerMeter: 1, map: { src: '', width: 0, height: 0 }, objects: [], entries: [] },
    mapPng: '',
  });
  const publish = async () => (await (await request('/v1/festivals/test-festival/publications',
    'editor-b', snapshot('Esimene'), 'POST')).json()).id;
  const id = await publish();
  const independent = await publish();
  const path = '/v1/publications/' + id;
  const read = async key => (await request('/share/' + key)).text();
  const update = (revision, name, user = 'editor-a') =>
    request(path, user, snapshot(name), 'PUT', { 'If-Match': '"' + revision + '"' });
  const current = async () => (await (await request('/v1/publications', 'editor-b')).json())
    .publications.find(view => view.id === id);
  const original = await current();
  assert.equal(original.revisionId, id);
  assert.equal((await request(path, 'editor-a', snapshot('Uus'))).status, 428);
  for (const [user, status] of [[null, 401], ['outsider', 404], ['reader', 404]]) {
    assert.equal((await update(id, 'Uus', user)).status, status);
  }
  const invalid = snapshot('Uus');
  invalid.plan.profile = 'TECHNICIAN';
  assert.equal((await request(path, 'editor-b', invalid, 'PUT', { 'If-Match': '"' + id + '"' })).status, 400);
  assert.equal(stored.size, 2);
  beforeWrite = () => { throw new Error('test storage failure'); };
  assert.equal((await update(id, 'Katkestus')).status, 503);
  assert.deepEqual(await current(), original);
  assert.match(await read(id), /Esimene/);

  beforeWrite = () => {};
  const changed = await update(id, 'Teine');
  assert.equal(changed.status, 200);
  const saved = await changed.json();
  assert.equal(saved.id, id);
  assert.notEqual(saved.revisionId, id);
  const latest = await current();
  assert.equal(latest.revisionId, saved.revisionId);
  assert.equal(latest.publishedAt, original.publishedAt);
  assert.equal(latest.updatedBy, 'Korraldaja A');
  assert.ok(Date.parse(latest.updatedAt));
  assert.deepEqual(await (await update(id, 'Teine')).json(), saved);
  assert.equal((await update(id, 'Vananenud', 'editor-b')).status, 409);
  assert.equal(stored.size, 3);
  assert.match(await read(id), /Teine/);
  assert.match(await read(independent), /Esimene/);
  assert.equal((await request('/share/' + saved.revisionId)).status, 404);

  // Another editor changes the link while the first upload is still writing to R2.
  beforeWrite = async () => {
    beforeWrite = () => {};
    assert.equal((await update(latest.revisionId, 'Kolmas', 'editor-b')).status, 200);
  };
  assert.equal((await update(latest.revisionId, 'Hilinenud')).status, 409);
  assert.match(await read(id), /Kolmas/);
  const third = await current();
  beforeWrite = async () => {
    assert.equal((await request(path + '/revoke', 'editor-b', undefined, 'POST')).status, 200);
  };
  assert.equal((await update(third.revisionId, 'Pooleli')).status, 409);
  assert.equal((await update(third.revisionId, 'Suletud')).status, 404);
  assert.equal((await request('/share/' + id)).status, 404);
  assert.equal((await request('/share/' + independent)).status, 200);
});

test('editors can revoke one snapshot without affecting a newer link to the same plan', async t => {
  const stored = new Map();
  const reads = [];
  const request = fixture(t, undefined, {
    PUBLICATIONS: {
      put: (key, value) => stored.set(key, value),
      get: key => {
        reads.push(key);
        return stored.has(key) ? { json: async () => JSON.parse(stored.get(key)) } : null;
      },
    },
    ASSETS: { fetch: async () => new Response('__PLAN_DATA__ __MAP_DATA__') },
  });
  const upload = {
    plan: { schemaVersion: 1, profile: 'PERMIT', name: 'Lava', exportedAt: '2026-11-30T12:00:00Z',
      pixelsPerMeter: 1, map: { src: '', width: 0, height: 0 }, objects: [], entries: [] },
    mapPng: '',
  };
  const publish = async festival => (await (await request('/v1/festivals/' + festival + '/publications',
    'editor-a', upload, 'POST')).json()).id;
  const first = await publish('test-festival');
  upload.plan.pixelsPerMeter = 2;
  const second = await publish('test-festival');
  const other = await publish('other-festival');
  const list = '/v1/publications';
  const close = id => list + '/' + id + '/revoke';
  const views = async user => (await (await request(list, user)).json()).publications;
  assert.equal((await request(list)).status, 401);
  assert.equal((await request(close(first), null, undefined, 'POST')).status, 401);
  for (const user of ['reader', 'outsider']) {
    assert.deepEqual(await views(user), []);
    assert.equal((await request(close(first), user, undefined, 'POST')).status, 404);
  }
  assert.equal((await views('editor-a')).length, 3);
  const team = await views('editor-b');
  assert.equal(team.length, 2);
  assert.ok(team.every(p => p.festivalName === 'Testfestival 2026' && p.planName === 'Lava'
    && p.publishedBy === 'Korraldaja A' && p.revokedAt === null && Date.parse(p.publishedAt)));
  assert.equal((await request(close(other), 'editor-b', undefined, 'POST')).status, 404);
  assert.equal((await request(close(first), 'editor-b')).status, 404);
  assert.equal((await request('/share/' + first)).status, 200);
  assert.equal((await request(close(first), 'editor-b', undefined, 'POST')).status, 200);
  const closed = (await views('editor-a')).find(p => p.id === first);
  assert.ok(Date.parse(closed.revokedAt));
  assert.equal((await request(close(first), 'editor-a', undefined, 'POST')).status, 200);
  assert.deepEqual((await views('editor-b')).find(p => p.id === first), closed);
  const blocked = await request('/share/' + first);
  assert.equal(blocked.status, 404);
  assert.deepEqual(await blocked.json(), { error: 'not_found' });
  assert.deepEqual(reads, ['v2/' + first]);
  const active = await request('/share/' + second);
  assert.equal(active.status, 200);
  assert.match(active.headers.get('Cache-Control'), /no-store/);
  assert.match(await active.text(), /"pixelsPerMeter":2/);
  assert.equal((await request('/share/' + other)).status, 200);
  // Existing links lack festival ownership. Orphaned new uploads must never become legacy links.
  const legacy = crypto.randomUUID();
  const orphan = crypto.randomUUID();
  stored.set('v1/' + legacy, JSON.stringify(upload));
  stored.set('v2/' + orphan, JSON.stringify(upload));
  assert.equal((await request('/share/' + legacy)).status, 200);
  assert.equal((await request('/share/' + orphan)).status, 404);
  assert.equal((await request(close(legacy), 'editor-a', undefined, 'POST')).status, 404);
  assert.equal((await views('editor-a')).length, 3);
});

test('browser sign-in returns only the account’s festival metadata and grants no desktop API access', async t => {
  const { publicKey, privateKey } = await generateKeyPair('RS256');
  const sign = (subject, client) => new SignJWT({})
    .setProtectedHeader({ alg: 'RS256' }).setSubject(subject).setIssuer('https://accounts.google.com')
    .setAudience(client).setExpirationTime('1m').sign(privateKey);
  const request = fixture(t, (token, client) => verifyGoogleIdentity(token, client, publicKey));
  const desktop = await sign('editor-a', audience);
  const browser = await sign('editor-b', webAudience);
  const outsider = await sign('outsider', webAudience);
  const path = '/v1/team/festivals';

  assert.deepEqual(await (await request('/v1/team/config')).json(), { clientId: webAudience });
  assert.equal((await request(festivalPath, desktop, base)).status, 200);
  assert.equal((await request(otherPath, desktop, {
    ...base, driveFolderId: 'other-folder', driveFileId: 'other-base',
  })).status, 200);
  assert.equal((await request(path)).status, 401);
  assert.equal((await request(path, desktop)).status, 401);
  assert.equal((await request('/v1/festivals', browser)).status, 401);
  assert.equal((await request('/v1/publications', browser)).status, 401);
  assert.equal((await request('/v1/publications/00000000-0000-0000-0000-000000000001/revoke',
    browser, undefined, 'POST')).status, 401);
  assert.equal((await request(festivalPath + '/revisions', browser, left)).status, 401);
  assert.deepEqual(await (await request(path, outsider)).json(), { festivals: [] });

  const response = await request(path, browser);
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('Cache-Control'), 'private, no-store');
  assert.deepEqual(await response.json(), { festivals: [{
    id: 'test-festival', name: 'Testfestival 2026', role: 'editor',
    plans: [{ id: 'test-plan', name: 'Pilvekatse', status: 'current',
      revisions: [{ driveModifiedAt: null, driveModifiedBy: null }] }],
  }] });
});

test('only festival members can see private file links, and only editors can add plans', async t => {
  const request = fixture(t);
  assert.equal((await request('/v1/festivals')).status, 401);
  assert.equal((await request(festivalPath, 'reader', base)).status, 404);
  assert.equal((await request(festivalPath, 'outsider', base)).status, 404);
  assert.equal((await request(festivalPath, 'editor-a', { ...base, driveFolderId: 'other-folder' })).status, 409);
  assert.equal((await request(festivalPath, 'editor-a', base)).status, 200);
  assert.equal((await request(otherPath, 'editor-a', {
    ...base, driveFolderId: 'other-folder', driveFileId: 'other-base',
  })).status, 200);

  const result = await request('/v1/festivals', 'reader');
  assert.equal(result.headers.get('Cache-Control'), 'private, no-store');
  assert.deepEqual(await result.json(), { subject: 'reader', festivals: [
    { id: 'test-festival', name: 'Testfestival 2026', driveFolderId: 'test-folder', role: 'reader', plans: [
      { id: 'test-plan', name: 'Pilvekatse', status: 'current', revisions: [
        { driveFileId: 'base-file', sha256: fixtureHash, driveModifiedAt: null, driveModifiedBy: null },
      ] },
    ] },
  ] });
  assert.deepEqual(await (await request('/v1/festivals', 'outsider')).json(), { subject: 'outsider', festivals: [] });
});

test('a scoped check shows the first editor a later conflict and its resolution', async t => {
  const request = fixture(t);
  const check = async user => (await (await request('/v1/festivals?planId=test-plan', user)).json()).festivals;
  await request(festivalPath, 'editor-a', base);
  const first = await request(festivalPath + '/revisions', 'editor-a', left);
  assert.equal((await first.json()).conflict, false);
  const initial = await check('editor-a');
  assert.equal(initial.length, 1);
  assert.equal(initial[0].plans[0].status, 'current');
  assert.deepEqual(await check('outsider'), []);
  assert.equal((await request('/v1/festivals?planId=bad%2Fid', 'editor-a')).status, 400);
  const second = await request(festivalPath + '/revisions', 'editor-b', { ...left, driveFileId: 'right-file' });
  assert.equal((await second.json()).conflict, true);
  const [plan] = (await check('editor-a'))[0].plans;
  assert.equal(plan.status, 'conflict');
  assert.deepEqual(plan.revisions.map(r => r.driveFileId), ['left-file', 'right-file']);
  await request(festivalPath + '/resolve', 'editor-b', {
    chosenFileId: 'right-file', expectedHeads: ['left-file', 'right-file'],
  }, 'POST');
  const [resolved] = (await check('editor-a'))[0].plans;
  assert.equal(resolved.status, 'current');
  assert.deepEqual(resolved.revisions.map(r => r.driveFileId), ['right-file']);
});

test('two editors can register branches without losing either; retry preserves the same revision', async t => {
  const request = fixture(t);
  assert.equal((await request(festivalPath, 'editor-a', base)).status, 200);
  assert.equal((await request(festivalPath, 'editor-a', base)).status, 200);
  assert.equal((await request(festivalPath, 'editor-a', { ...base, name: 'Replaced name' })).status, 409);

  const path = festivalPath + '/revisions';
  const results = await Promise.all([
    request(path, 'editor-a', left),
    request(path, 'editor-b', { ...left, driveFileId: 'right-file' }),
  ]);
  assert.deepEqual(results.map(result => result.status), [200, 200]);
  assert.equal((await request(path, 'editor-a', left)).status, 200);
  assert.equal((await request(path, 'editor-a', { ...left, sha256: fixtureHash })).status, 409);
  assert.equal((await request(path, 'editor-b', {
    ...left, driveFileId: 'stale', baseFileId: 'missing-base',
  })).status, 409);

  const { festivals } = await (await request('/v1/festivals', 'editor-b')).json();
  const [plan] = festivals[0].plans;
  assert.equal(plan.status, 'conflict');
  assert.deepEqual(plan.revisions.map(revision => revision.driveFileId), ['left-file', 'right-file']);
  assert.equal((await request(path, 'editor-a', {
    ...left, driveFileId: 'left-followup', baseFileId: 'left-file', sha256: 'c'.repeat(64),
  })).status, 200);
  const afterEdit = await (await request('/v1/festivals', 'editor-b')).json();
  const conflict = afterEdit.festivals[0].plans[0];
  assert.equal(conflict.status, 'conflict');
  assert.deepEqual(conflict.revisions.map(revision => revision.driveFileId), ['left-followup', 'right-file']);
});

test('history is limited to five additions, flags parallel heads and requires festival membership', async t => {
  const request = fixture(t);
  assert.equal((await request(festivalPath, 'editor-a', base)).status, 200);
  const path = festivalPath + '/revisions';
  for (let i = 1; i <= 6; i++) {
    assert.equal((await request(path, 'editor-a', {
      ...left, driveFileId: 'history-' + i,
      driveModifiedAt: '2026-11-30T12:00:00Z', driveModifiedBy: 'Drive’i muutja',
      baseFileId: i === 1 ? 'base-file' : 'history-' + (i - 1),
    })).status, 200);
  }
  assert.equal((await request(path, 'editor-b', {
    ...left, driveFileId: 'parallel', baseFileId: 'history-5',
  })).status, 200);
  assert.equal((await request(path, 'outsider')).status, 404);
  const response = await request(path, 'reader');
  assert.equal(response.status, 200);
  const { revisions } = await response.json();
  assert.deepEqual(revisions.map(r => r.driveFileId), ['parallel', 'history-6', 'history-5', 'history-4', 'history-3']);
  assert.deepEqual(revisions.filter(r => r.head).map(r => r.driveFileId), ['parallel', 'history-6']);
  assert.deepEqual(revisions.filter(r => r.conflict).map(r => r.driveFileId), ['parallel', 'history-6']);
  assert.equal(revisions[0].recordedBy, null);
  assert.equal(revisions[1].recordedBy, 'Korraldaja A');
  assert.equal(revisions[1].driveModifiedAt, '2026-11-30T12:00:00.000Z');
  assert.equal(revisions[1].driveModifiedBy, 'Drive’i muutja');
  const listing = await (await request('/v1/festivals', 'reader')).json();
  assert.equal(listing.festivals[0].plans[0].revisions[0].driveModifiedBy, 'Drive’i muutja');
  assert.ok(Number.isFinite(Date.parse(revisions[1].recordedAt)));
});

test('only an editor can choose an active branch, and changing heads requires a fresh choice', async t => {
  const request = fixture(t);
  assert.equal((await request(festivalPath, 'editor-a', base)).status, 200);
  const revisions = festivalPath + '/revisions';
  const resolve = festivalPath + '/resolve';
  assert.equal((await request(revisions, 'editor-a', left)).status, 200);
  assert.equal((await request(revisions, 'editor-b', { ...left, driveFileId: 'right' })).status, 200);
  const choice = { chosenFileId: 'left-file', expectedHeads: ['left-file', 'right'] };
  assert.equal((await request(resolve, 'reader', choice, 'POST')).status, 404);
  assert.equal((await request(revisions, 'editor-b', { ...left, driveFileId: 'late' })).status, 200);
  assert.equal((await request(resolve, 'editor-a', choice, 'POST')).status, 409);

  choice.expectedHeads.push('late');
  assert.equal((await request(resolve, 'editor-a', choice, 'POST')).status, 200);
  const listing = await (await request('/v1/festivals', 'reader')).json();
  const [plan] = listing.festivals[0].plans;
  assert.equal(plan.status, 'current');
  assert.deepEqual(plan.revisions.map(r => r.driveFileId), ['left-file']);

  const history = await (await request(revisions, 'reader')).json();
  assert.deepEqual(history.revisions.map(r => r.driveFileId), ['late', 'right', 'left-file', 'base-file']);
  assert.deepEqual(history.revisions.filter(r => r.head).map(r => r.driveFileId), ['left-file']);

  assert.equal((await request(revisions, 'editor-b', { ...left, driveFileId: 'right-edit', baseFileId: 'right' })).status, 200);
  const afterLateEdit = await (await request('/v1/festivals', 'reader')).json();
  assert.equal(afterLateEdit.festivals[0].plans[0].status, 'conflict');
});

test('Google subjects require a signed, unexpired token for this OAuth client', async () => {
  const { publicKey, privateKey } = await generateKeyPair('RS256');
  const { privateKey: wrongKey } = await generateKeyPair('RS256');
  const sign = (aud, expiry, key = privateKey, issuer = 'https://accounts.google.com') => new SignJWT({})
    .setProtectedHeader({ alg: 'RS256' }).setSubject('editor-a').setIssuer(issuer)
    .setAudience(aud).setExpirationTime(expiry).sign(key);
  const now = Math.floor(Date.now() / 1000);
  assert.deepEqual(await verifyGoogleIdentity(await sign(audience, now + 60), audience, publicKey),
    { subject: 'editor-a', name: '' });
  await assert.rejects(verifyGoogleIdentity(await sign('different-client', now + 60), audience, publicKey));
  await assert.rejects(verifyGoogleIdentity(await sign(audience, now - 60), audience, publicKey));
  await assert.rejects(verifyGoogleIdentity(await sign(audience, now + 60, wrongKey), audience, publicKey));
  await assert.rejects(verifyGoogleIdentity(
    await sign(audience, now + 60, privateKey, 'https://wrong.example'), audience, publicKey));
});
