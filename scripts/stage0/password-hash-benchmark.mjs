import { randomBytes, scrypt, webcrypto } from "node:crypto";
import { promisify } from "node:util";

const scryptAsync = promisify(scrypt);
const samples = Number.parseInt(process.argv[2] ?? "5", 10);

if (!Number.isInteger(samples) || samples < 1 || samples > 25) {
    throw new Error("sample count must be an integer from 1 to 25");
}

async function measure(name, derive) {
    const cpuMilliseconds = [];
    const wallMilliseconds = [];
    for (let sample = 0; sample < samples; sample += 1) {
        const startCpu = process.cpuUsage();
        const startWall = performance.now();
        await derive();
        const elapsedCpu = process.cpuUsage(startCpu);
        cpuMilliseconds.push((elapsedCpu.user + elapsedCpu.system) / 1000);
        wallMilliseconds.push(performance.now() - startWall);
    }
    const median = (values) => [...values].sort((left, right) => left - right)[Math.floor(values.length / 2)];
    return {
        name,
        samples,
        medianCpuMs: Number(median(cpuMilliseconds).toFixed(2)),
        minimumCpuMs: Number(Math.min(...cpuMilliseconds).toFixed(2)),
        maximumCpuMs: Number(Math.max(...cpuMilliseconds).toFixed(2)),
        medianWallMs: Number(median(wallMilliseconds).toFixed(2)),
        freeWorkerCpuLimitMs: 10,
        locallyWithinFreeWorkerCpuLimit: Math.max(...cpuMilliseconds) <= 10,
    };
}

const password = Buffer.from("Plaanisepp stage 0 password benchmark", "utf8");
const salt = randomBytes(16);
const results = [];
const pbkdf2Key = await webcrypto.subtle.importKey("raw", password, "PBKDF2", false, ["deriveBits"]);

results.push(await measure("WebCrypto PBKDF2-HMAC-SHA256/600000", () =>
    webcrypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations: 600_000 }, pbkdf2Key, 256)));

results.push(await measure("scrypt/N=131072,r=8,p=1", () =>
    scryptAsync(password, salt, 32, { N: 131_072, r: 8, p: 1, maxmem: 192 * 1024 * 1024 })));

process.stdout.write(`${JSON.stringify({
    runtime: process.version,
    openssl: process.versions.openssl,
    platform: `${process.platform}/${process.arch}`,
    results,
}, null, 2)}\n`);
