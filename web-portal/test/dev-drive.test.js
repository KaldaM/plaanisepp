import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readerToken } from '../scripts/dev-drive.js';

const account = 'reader@test.iam.gserviceaccount.com';

test('local IAM exchange requests read-only Drive access and renews five minutes early', async t => {
  t.mock.timers.enable({ apis: ['Date'], now: 1_800_000_000_000 });
  const result = await readerToken(account, async () => 'admin', async (url, options) => {
    assert.equal(url, 'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/' + account + ':generateAccessToken');
    assert.equal(options.headers.Authorization, 'Bearer admin');
    assert.equal(options.redirect, 'error');
    assert.deepEqual(JSON.parse(options.body), {
      scope: ['https://www.googleapis.com/auth/drive.readonly'], lifetime: '3600s',
    });
    return Response.json({ accessToken: 'reader', expireTime: new Date(Date.now() + 3600000).toISOString() });
  });
  assert.deepEqual(result, { accessToken: 'reader', refreshIn: 55 * 60000 });
});

test('local reader rejects invalid accounts, IAM failures and stale or malformed credentials', async () => {
  await assert.rejects(readerToken('wrong/account', async () => 'admin'), /DRIVE_READER_ACCOUNT/);
  const issue = response => readerToken(account, async () => 'admin', async () => response);
  await assert.rejects(issue(new Response('private details', { status: 403 })), /^Error: Google IAM tagastas HTTP 403\./);
  const future = new Date(Date.now() + 3600000).toISOString();
  await assert.rejects(issue(Response.json({ accessToken: 'expired', expireTime: new Date().toISOString() })), /vigase/);
  await assert.rejects(issue(Response.json({ accessToken: 'bad\nOTHER=value', expireTime: future })), /vigase/);
  await assert.rejects(issue(Response.json({ expireTime: future })), /vigase/);
});
