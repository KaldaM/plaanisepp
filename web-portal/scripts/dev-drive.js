import { execFile, spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { mkdtemp, readFile, rename, rm, utimes, writeFile } from 'node:fs/promises';
import { homedir, tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { parseEnv, promisify } from 'node:util';

const profile = join(homedir(), '.local/share/plaanisepp-drive-test');
const bundled = join(profile, 'google-cloud-sdk/bin/gcloud');
const gcloud = existsSync(bundled) ? bundled : 'gcloud';
const googleEnv = {
  ...process.env,
  CLOUDSDK_CONFIG: join(profile, 'config'),
  CLOUDSDK_CORE_DISABLE_USAGE_REPORTING: 'true',
  CLOUDSDK_COMPONENT_MANAGER_DISABLE_UPDATE_CHECK: 'true',
};

async function userToken() {
  try {
    const { stdout } = await promisify(execFile)(gcloud, ['auth', 'print-access-token', '--quiet'],
      { env: googleEnv, timeout: 30000 });
    return stdout.trim();
  } catch {
    throw new Error('Kontrolli Google Cloud CLI paigaldust ja käivita npm run drive:login.');
  }
}

export async function readerToken(account, authorize = userToken, request = fetch) {
  if (!/^[a-z0-9-]+@[a-z0-9-]+\.iam\.gserviceaccount\.com$/.test(account)) {
    throw new Error('Kontrolli .dev.vars failis DRIVE_READER_ACCOUNT aadressi.');
  }
  const token = await authorize();
  const response = await request(
    'https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/' + account + ':generateAccessToken', {
      method: 'POST', redirect: 'error', signal: AbortSignal.timeout(30000),
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify({ scope: ['https://www.googleapis.com/auth/drive.readonly'], lifetime: '3600s' }),
    });
  if (!response.ok) throw new Error('Google IAM tagastas HTTP ' + response.status + '. Kontrolli teenusekonto õigusi.');
  const { accessToken, expireTime } = await response.json();
  const refreshIn = Date.parse(expireTime) - Date.now() - 5 * 60_000;
  if (typeof accessToken !== 'string' || !/^[A-Za-z0-9._~+\/-]+=*$/.test(accessToken)
      || !(refreshIn > 0 && refreshIn <= 3_600_000)) {
    throw new Error('Google IAM tagastas vigase lugemisloa.');
  }
  return { accessToken, refreshIn };
}

async function start() {
  const { DRIVE_READER_ACCOUNT: account, DRIVE_READER_FOLDER_ID: folder } = parseEnv(await readFile('.dev.vars', 'utf8'));
  if (!/^[\w-]+$/.test(folder ?? '')) throw new Error('Kontrolli .dev.vars failis DRIVE_READER_FOLDER_ID väärtust.');
  const directory = await mkdtemp(join(tmpdir(), 'plaanisepp-drive-'));
  const file = join(directory, 'reader.env');
  let timer;
  let stopped = false;
  async function update() {
    const { accessToken, refreshIn } = await readerToken(account);
    await writeFile(file + '.new', `DRIVE_READER_FOLDER_ID=${folder}\nDRIVE_READER_TOKEN=${accessToken}\n`, { mode: 0o600 });
    await rename(file + '.new', file);
    console.log('Drive’i lugemisluba uuendatud.');
    return refreshIn;
  }
  async function refresh() {
    let delay = 60_000;
    try {
      const next = await update();
      // Wrangler watches the config, but changing the env file alone leaves old bindings in memory.
      const now = new Date();
      await utimes('wrangler.toml', now, now);
      delay = next;
    } catch (error) {
      console.error(error.message, 'Proovin minuti pärast uuesti.');
    }
    if (!stopped) timer = setTimeout(refresh, delay);
  }
  try {
    timer = setTimeout(refresh, await update());
    const worker = spawn('npx', ['--yes', 'wrangler@4.169.1', 'dev', '--local', '--ip', '127.0.0.1',
      '--port', '8787', '--env-file', file], { stdio: 'inherit' });
    // The terminal sends Ctrl+C to the whole process group. Wait for Wrangler to finish cleanup.
    process.once('SIGINT', () => worker.kill('SIGINT'));
    process.once('SIGTERM', () => worker.kill('SIGTERM'));
    process.exitCode = await new Promise((resolve, reject) => {
      worker.once('error', reject);
      worker.once('exit', code => resolve(code ?? 1));
    });
  } finally {
    stopped = true;
    clearTimeout(timer);
    await rm(directory, { recursive: true, force: true });
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  if (process.argv[2] === 'login') {
    const login = spawn(gcloud, ['auth', 'login'], { env: googleEnv, stdio: 'inherit' });
    login.on('error', () => {
      console.error('Google Cloud CLI käivitamine ebaõnnestus.');
      process.exitCode = 1;
    });
    login.on('exit', code => { process.exitCode = code ?? 1; });
  } else {
    start().catch(error => {
      console.error(error.message);
      process.exitCode = 1;
    });
  }
}
