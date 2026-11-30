import { mkdir, readFile, writeFile } from 'node:fs/promises';

const source = new URL('../../planner-core/src/main/resources/web-view/', import.meta.url);
const target = new URL('../public/viewer/', import.meta.url);
const template = await readFile(new URL('index.html', source), 'utf8');
const inlineScript = '<script>\n__CLIENT_SCRIPT__\n</script>';
if (!template.includes(inlineScript)) throw new Error('Veebivaate mallis puudub kliendi kohatäitja.');
await mkdir(target, { recursive: true });
await Promise.all([
  writeFile(new URL('v1.txt', target), template.replace(inlineScript, '<script src="/viewer/v1.js"></script>')),
  writeFile(new URL('v1.js', target), await readFile(new URL('client.js', source), 'utf8')),
]);
