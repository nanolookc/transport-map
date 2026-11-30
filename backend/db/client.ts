import { drizzle } from "drizzle-orm/bun-sql";
import { SQL } from "bun";

const databaseUrl =
  process.env.DATABASE_URL ||
  "postgres://localbus:localbus@localhost:5439/localbus";

const poolMax = Number(process.env.DATABASE_POOL_MAX ?? 3);
const writePoolMax = Number(process.env.DATABASE_WRITE_POOL_MAX ?? 1);
const connectionMaxLifetimeSeconds = Number(
  process.env.DATABASE_MAX_LIFETIME_SECONDS ?? 0,
);
const connectionTimeoutSeconds = Number(
  process.env.DATABASE_CONNECTION_TIMEOUT_SECONDS ?? 10,
);
const connectionTimeout =
  Number.isFinite(connectionTimeoutSeconds) && connectionTimeoutSeconds > 0
    ? connectionTimeoutSeconds
    : 10;

export const sqlClient = new SQL({
  url: databaseUrl,
  max: Number.isFinite(poolMax) && poolMax > 0 ? poolMax : 10,
  connectionTimeout,
  maxLifetime:
    Number.isFinite(connectionMaxLifetimeSeconds) &&
    connectionMaxLifetimeSeconds >= 0
      ? connectionMaxLifetimeSeconds
      : 0,
});
export const db = drizzle({ client: sqlClient });

// Ingest writes are generated as multi-row VALUES statements, so their SQL text
// changes with every batch size. Keep them out of the long-lived prepared pool:
// otherwise each connection retains an unbounded number of named statements.
const createWriteSqlClient = () =>
  new SQL({
    url: databaseUrl,
    max: Number.isFinite(writePoolMax) && writePoolMax > 0 ? writePoolMax : 1,
    maxLifetime: 0,
    connectionTimeout,
    prepare: false,
  });

// `let` exports are live ESM bindings: importers see the replacement after a reset.
export let writeSqlClient = createWriteSqlClient();
export let writeDb = drizzle({ client: writeSqlClient });

/**
 * Drop the write pool and start a fresh one.
 *
 * A query on a connection whose network path silently died (no FIN/RST) waits
 * forever: Bun SQL has no per-query timeout. Closing the client rejects every
 * in-flight query on it with "Connection closed", so the caller's await settles
 * and nothing keeps writing through the old pool.
 */
export const resetWriteClient = async () => {
  const stale = writeSqlClient;
  writeSqlClient = createWriteSqlClient();
  writeDb = drizzle({ client: writeSqlClient });
  await stale.close({ timeout: 0 }).catch(() => undefined);
};
