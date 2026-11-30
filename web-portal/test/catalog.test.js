import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { test } from 'node:test';
import { SignJWT, generateKeyPair } from 'jose';
import { createCatalog, verifyGoogleIdentity } from '../src/catalog.js';

const migration = readFileSync(new URL('../migrations/0001_catalog.sql', import.meta.url), 'utf8');
const fixtureHash = 'a'.repeat(64);
const audience = 'test-client';
const festivalPath = '/v1/festivals/test-festival/plans/test-plan';
const otherPath = '/v1/festivals/other-festival/plans/other-plan';
const base = { name: 'Pilvekatse', driveFileId: 'base-file', driveFolderId: 'test-folder', sha256: fixtureHash };
const left = { driveFileId: 'left-file', baseFileId: 'base-file', driveFolderId: 'test-folder', sha256: 'b'.repeat(64) };

function fixture(t) {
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
    GOOGLE_CLIENT_ID: audience,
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
  const app = createCatalog(async token => token);
  return (path, user, body) => app.fetch(new Request('https://catalog.example' + path, {
    method: body === undefined ? 'GET' : 'PUT',
    headers: {
      ...(user ? { Authorization: 'Bearer ' + user } : {}),
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  }), env);
}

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
        { driveFileId: 'base-file', sha256: fixtureHash },
      ] },
    ] },
  ] });
  assert.deepEqual(await (await request('/v1/festivals', 'outsider')).json(), { subject: 'outsider', festivals: [] });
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
});

test('Google subjects require a signed, unexpired token for this OAuth client', async () => {
  const { publicKey, privateKey } = await generateKeyPair('RS256');
  const { privateKey: wrongKey } = await generateKeyPair('RS256');
  const sign = (aud, expiry, key = privateKey, issuer = 'https://accounts.google.com') => new SignJWT({})
    .setProtectedHeader({ alg: 'RS256' }).setSubject('editor-a').setIssuer(issuer)
    .setAudience(aud).setExpirationTime(expiry).sign(key);
  const now = Math.floor(Date.now() / 1000);
  assert.equal(await verifyGoogleIdentity(await sign(audience, now + 60), audience, publicKey), 'editor-a');
  await assert.rejects(verifyGoogleIdentity(await sign('different-client', now + 60), audience, publicKey));
  await assert.rejects(verifyGoogleIdentity(await sign(audience, now - 60), audience, publicKey));
  await assert.rejects(verifyGoogleIdentity(await sign(audience, now + 60, wrongKey), audience, publicKey));
  await assert.rejects(verifyGoogleIdentity(
    await sign(audience, now + 60, privateKey, 'https://wrong.example'), audience, publicKey));
});
