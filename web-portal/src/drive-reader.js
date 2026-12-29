const maxBytes = 110 * 1024 * 1024;
const unavailable = status => new Response(null, { status, headers: { 'Cache-Control': 'private, no-store' } });

async function readerToken(env, driveFetch) {
  if (!env.DRIVE_READER_OIDC) return env.DRIVE_READER_TOKEN;
  if (!env.DRIVE_READER_PROVIDER || !env.DRIVE_READER_ACCOUNT) return null;

  // Exchange the Worker's identity for a short-lived Google credential, then
  // request only Drive read access as the festival's viewer service account.
  const exchange = await driveFetch('https://sts.googleapis.com/v1/token', {
    method: 'POST', redirect: 'manual',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      audience: env.DRIVE_READER_PROVIDER,
      grantType: 'urn:ietf:params:oauth:grant-type:token-exchange',
      requestedTokenType: 'urn:ietf:params:oauth:token-type:access_token',
      subjectTokenType: 'urn:ietf:params:oauth:token-type:jwt',
      subjectToken: await env.DRIVE_READER_OIDC.getToken(),
      scope: 'https://www.googleapis.com/auth/cloud-platform',
    }),
  });
  if (!exchange.ok) return null;
  const { access_token } = await exchange.json();
  if (!access_token) return null;
  const account = encodeURIComponent(env.DRIVE_READER_ACCOUNT);
  const response = await driveFetch(
    'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/' + account + ':generateAccessToken', {
      method: 'POST', redirect: 'manual',
      headers: { Authorization: 'Bearer ' + access_token, 'Content-Type': 'application/json' },
      body: JSON.stringify({ scope: ['https://www.googleapis.com/auth/drive.readonly'], lifetime: '600s' }),
    });
  if (!response.ok) return null;
  return (await response.json()).accessToken;
}

export async function readDriveRevision(env, subject, planId, fileId, method, driveFetch) {
  if (!env.DRIVE_READER_FOLDER_ID) return unavailable(404);
  const revision = await env.CATALOG.prepare(`
    SELECT f.drive_folder_id AS folderId, r.sha256
      FROM plan_revisions r JOIN plans p ON p.id = r.plan_id
      JOIN festivals f ON f.id = p.festival_id
      JOIN festival_members m ON m.festival_id = f.id
     WHERE m.google_subject = ? AND p.id = ? AND r.drive_file_id = ? AND f.drive_folder_id = ?
  `).bind(subject, planId, fileId, env.DRIVE_READER_FOLDER_ID).first();
  if (!revision) return unavailable(404);
  const token = await readerToken(env, driveFetch);
  if (!token) return unavailable(503);

  const file = 'https://www.googleapis.com/drive/v3/files/' + fileId + '?supportsAllDrives=true';
  // Workers supports manual redirects. Only a direct Google response may supply plan data.
  const options = { headers: { Authorization: 'Bearer ' + token }, redirect: 'manual' };
  const metadata = await driveFetch(file + '&fields=name,parents,trashed,size,sha256Checksum,capabilities(canDownload)', options);
  if (!metadata.ok) return unavailable(metadata.status === 401 ? 503 : 502);
  const info = await metadata.json();
  if (info.trashed !== false || !info.capabilities?.canDownload || info.parents?.length !== 1
      || info.parents[0] !== revision.folderId || !/\.pplan$/i.test(info.name)
      || info.sha256Checksum !== revision.sha256) return unavailable(409);
  const size = Number(info.size);
  if (!Number.isSafeInteger(size) || size <= 0 || size > maxBytes) return unavailable(413);

  const headers = {
    'Cache-Control': 'private, no-store',
    'Content-Type': 'application/octet-stream',
    'X-Content-Type-Options': 'nosniff',
    'X-Plan-Folder': revision.folderId,
    'X-Plan-SHA256': revision.sha256,
  };
  if (method === 'HEAD') return new Response(null, { headers });
  const media = await driveFetch(file + '&alt=media', options);
  if (media.status !== 200 || !media.body) return unavailable(media.status === 401 ? 503 : 502);
  if (media.headers.has('Content-Length') && Number(media.headers.get('Content-Length')) !== size) {
    await media.body.cancel();
    return unavailable(409);
  }
  // The desktop verifies the streamed bytes against the original catalogue hash before importing.
  return new Response(media.body, { headers });
}
