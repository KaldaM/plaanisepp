import { createHash, randomUUID } from "node:crypto";
import { mkdtemp, open, readFile, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";

const sha256 = (value) => createHash("sha256").update(value).digest("hex");

async function createOnce(directory, revision) {
    const path = join(directory, `${revision.fileId}.json`);
    const handle = await open(path, "wx");
    try {
        await handle.writeFile(`${JSON.stringify(revision)}\n`, "utf8");
    } finally {
        await handle.close();
    }
    return path;
}

async function createIdempotently(directory, revision) {
    try {
        await createOnce(directory, revision);
        return "CREATED";
    } catch (error) {
        if (error.code !== "EEXIST") {
            throw error;
        }
        const stored = JSON.parse(await readFile(join(directory, `${revision.fileId}.json`), "utf8"));
        if (stored.operationId !== revision.operationId || stored.sha256 !== revision.sha256) {
            throw new Error(`fileId ${revision.fileId} is already bound to another operation or payload`);
        }
        return "ALREADY_COMMITTED";
    }
}

function heads(revisions) {
    const referencedBases = new Set(revisions.map((revision) => revision.baseRevisionFileId).filter(Boolean));
    return revisions.filter((revision) => !referencedBases.has(revision.fileId));
}

const directory = await mkdtemp(join(tmpdir(), "plaanisepp-stage0-"));
try {
    const planId = randomUUID();
    const base = {
        contractVersion: "1",
        kind: "plaanisepp-plan-revision",
        planId,
        fileId: "drive-base-id",
        baseRevisionFileId: null,
        operationId: randomUUID(),
        sha256: sha256("base"),
    };
    const left = {
        ...base,
        fileId: "drive-left-id",
        baseRevisionFileId: base.fileId,
        operationId: randomUUID(),
        sha256: sha256("left payload"),
    };
    const right = {
        ...base,
        fileId: "drive-right-id",
        baseRevisionFileId: base.fileId,
        operationId: randomUUID(),
        sha256: sha256("right payload"),
    };

    await createOnce(directory, base);
    const concurrentResults = await Promise.all([
        createIdempotently(directory, left),
        createIdempotently(directory, right),
    ]);
    const retryResult = await createIdempotently(directory, left);
    const graphHeads = heads([base, left, right]);

    const result = {
        concurrentResults,
        retryResult,
        headFileIds: graphHeads.map((revision) => revision.fileId).sort(),
        conflictDetected: graphHeads.length > 1,
        lostPayloads: 2 - graphHeads.length,
    };
    if (!result.conflictDetected || result.lostPayloads !== 0 || retryResult !== "ALREADY_COMMITTED") {
        throw new Error(`contract invariant failed: ${JSON.stringify(result)}`);
    }
    process.stdout.write(`${JSON.stringify(result, null, 2)}\n`);
} finally {
    await rm(directory, { recursive: true, force: true });
}
