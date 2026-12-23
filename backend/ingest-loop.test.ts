import { afterAll, beforeAll, describe, expect, test } from "bun:test";
import {
  IngestTracker,
  StageTimeoutError,
  UPSTREAM_ERROR_AFTER,
  UpstreamError,
  startPollLoop,
  startWatchdog,
} from "./ingest-loop";

const quiet = { info: () => {}, warn: () => {}, error: () => {} };
const waitFor = async (check: () => boolean, timeoutMs = 5_000) => {
  const deadline = Date.now() + timeoutMs;
  while (!check()) {
    if (Date.now() > deadline) throw new Error("waitFor timed out");
    await Bun.sleep(10);
  }
};

describe("hung Tranzy request", () => {
  // An upstream that accepts the request and never answers.
  let server: ReturnType<typeof Bun.serve>;
  let aborted = 0;
  beforeAll(() => {
    server = Bun.serve({
      port: 0,
      fetch: (req) =>
        new Promise<Response>(() => {
          req.signal.addEventListener("abort", () => (aborted += 1));
        }),
    });
  });
  afterAll(() => server.stop(true));

  test("is aborted at the stage deadline and the loop keeps polling", async () => {
    const tracker = new IngestTracker(undefined, 1_000, quiet);
    let cycles = 0;
    const stop = startPollLoop({
      tracker,
      log: quiet,
      intervalMs: () => 10,
      cycle: async (t) => {
        cycles += 1;
        await t.stage("fetch-vehicles", { timeoutMs: 100 }, (signal) =>
          fetch(server.url, { signal }).then((r) => r.json()),
        );
      },
    });
    await waitFor(() => cycles >= 3);
    stop();

    expect(tracker.timeouts).toBeGreaterThanOrEqual(2);
    expect(tracker.recoveries).toBe(tracker.timeouts);
    expect(tracker.lastErrorStage).toBe("fetch-vehicles");
    expect(tracker.lastError).toContain("timed out");
    await waitFor(() => aborted >= 2);
  });
});

/**
 * TCP proxy in front of Postgres that can start silently dropping traffic in
 * both directions: the connection stays open, nothing arrives. That is what a
 * dead network path looks like to the client, and Bun SQL waits on it forever.
 */
const startBlackholeProxy = (target: { hostname: string; port: number }) => {
  const state = { blackhole: false };
  type Data = { upstream?: Bun.Socket<unknown>; pending: Uint8Array[] };
  const listener = Bun.listen<Data>({
    hostname: "127.0.0.1",
    port: 0,
    socket: {
      open(client) {
        client.data = { pending: [] };
        void Bun.connect({
          ...target,
          socket: {
            open(upstream) {
              client.data.upstream = upstream;
              for (const chunk of client.data.pending) upstream.write(chunk);
            },
            data(_upstream, chunk) {
              if (!state.blackhole) client.write(chunk);
            },
            close() {
              client.end();
            },
          },
        }).catch(() => client.end());
      },
      data(client, chunk) {
        if (state.blackhole) return;
        const upstream = client.data.upstream;
        if (upstream) upstream.write(chunk);
        else client.data.pending.push(new Uint8Array(chunk));
      },
      close(client) {
        client.data.upstream?.end();
      },
    },
  });
  return { state, port: listener.port, stop: () => listener.stop(true) };
};

const testDbUrl = new URL(
  process.env.TEST_DATABASE_URL ?? "postgres://localbus:localbus@127.0.0.1:5439/localbus",
);
const dbReachable = await Bun.connect({
  hostname: testDbUrl.hostname,
  port: Number(testDbUrl.port || 5432),
  socket: { data() {} },
})
  .then((socket) => {
    socket.end();
    return true;
  })
  .catch(() => false);

describe.skipIf(!dbReachable)("hung Postgres write", () => {
  let proxy: ReturnType<typeof startBlackholeProxy>;
  let client: typeof import("./db/client");
  const { sql } = require("drizzle-orm") as typeof import("drizzle-orm");

  beforeAll(async () => {
    proxy = startBlackholeProxy({
      hostname: testDbUrl.hostname,
      port: Number(testDbUrl.port || 5432),
    });
    const viaProxy = new URL(testDbUrl);
    viaProxy.hostname = "127.0.0.1";
    viaProxy.port = String(proxy.port);
    process.env.DATABASE_URL = viaProxy.toString();
    client = await import("./db/client");
  });
  afterAll(async () => {
    proxy.state.blackhole = false;
    await client.writeSqlClient.close({ timeout: 0 }).catch(() => {});
    await client.sqlClient.close({ timeout: 0 }).catch(() => {});
    proxy.stop();
  });

  test("is cancelled by resetting the pool, then writes resume", async () => {
    const tracker = new IngestTracker(undefined, 2_000, quiet);
    const write = (label: string) =>
      tracker.stage(
        label,
        { timeoutMs: 300, cancel: client.resetWriteClient },
        () => client.writeDb.execute(sql`select 1 as ok`),
      );

    await write("write-before");

    proxy.state.blackhole = true;
    const started = Date.now();
    const error = await write("write-snapshots").catch((e) => e);
    expect(error).toBeInstanceOf(StageTimeoutError);
    expect(error.stage).toBe("write-snapshots");
    // Deadline plus a quick cancel, not the cancel grace and not "forever".
    expect(Date.now() - started).toBeLessThan(1_500);
    expect(tracker.recoveries).toBe(1);

    // The network comes back; the fresh pool opens a new connection.
    proxy.state.blackhole = false;
    const rows = await write("write-after");
    expect(rows).toBeTruthy();
    expect(tracker.timeouts).toBe(1);
  });
});

describe("poll failure logging", () => {
  const collect = async (failure: () => Error, count: number) => {
    const lines: { level: "warn" | "error"; args: unknown[] }[] = [];
    const log = {
      info: () => {},
      warn: (...args: unknown[]) => void lines.push({ level: "warn", args }),
      error: (...args: unknown[]) => void lines.push({ level: "error", args }),
    };
    const stop = startPollLoop({
      tracker: new IngestTracker(undefined, 1_000, quiet),
      log,
      intervalMs: () => 1,
      cycle: (t) =>
        t.stage("fetch-vehicles", { timeoutMs: 1_000 }, () => Promise.reject(failure())),
    });
    await waitFor(() => lines.length >= count);
    stop();
    for (const { args } of lines) {
      expect(args).toHaveLength(1);
      expect(args[0]).not.toContain("\n");
    }
    return lines.map(({ level, args }) => ({ level, text: String(args[0]) }));
  };

  test("upstream failures warn first, then become errors", async () => {
    const lines = await collect(
      () => new UpstreamError(new Error("Transit API vehicles returned 502")),
      UPSTREAM_ERROR_AFTER,
    );
    for (const line of lines.slice(0, UPSTREAM_ERROR_AFTER - 1)) {
      expect(line.level).toBe("warn");
      expect(line.text).toContain("returned 502");
      // What the Grafana alert matches.
      expect(line.text).not.toMatch(/\berror\b/i);
    }
    const escalated = lines[UPSTREAM_ERROR_AFTER - 1]!;
    expect(escalated.level).toBe("error");
    expect(escalated.text).toMatch(/\berror\b/i);
  });

  test("unexpected failures are errors at once, with cause and stack", async () => {
    const [line] = await collect(
      () => new Error("Failed query:\ninsert", { cause: new Error("Connection closed") }),
      1,
    );
    expect(line!.level).toBe("error");
    expect(line!.text).toMatch(/\berror\b/i);
    expect(line!.text).toContain("Connection closed");
    expect(line!.text).toContain("ingest-loop.test.ts");
  });
});

describe("recovery without overlapping cycles", () => {
  test("a stuck stage that cancels cleanly fails one cycle, the next ones run alone", async () => {
    const tracker = new IngestTracker(undefined, 1_000, quiet);
    let inFlight = 0;
    let maxInFlight = 0;
    let cycles = 0;
    let release: (() => void) | null = null;

    const stop = startPollLoop({
      tracker,
      log: quiet,
      intervalMs: () => 5,
      cycle: async (t) => {
        cycles += 1;
        inFlight += 1;
        maxInFlight = Math.max(maxInFlight, inFlight);
        try {
          await t.stage(
            "write-live-states",
            { timeoutMs: 50, cancel: () => release?.() },
            () =>
              cycles === 1
                ? new Promise<void>((_, reject) => {
                    release = () => reject(new Error("Connection closed"));
                  })
                : Promise.resolve(),
          );
        } finally {
          inFlight -= 1;
        }
      },
    });
    await waitFor(() => cycles >= 4);
    stop();

    expect(maxInFlight).toBe(1);
    expect(tracker.timeouts).toBe(1);
    expect(tracker.consecutiveFailures).toBe(0);
    expect(tracker.lastCycleOkAtMs).not.toBeNull();
    expect(tracker.snapshot().lastErrorStage).toBe("write-live-states");
  });

  test("an operation that ignores cancel is wedged: watchdog gives up, no new cycle starts", async () => {
    const tracker = new IngestTracker(undefined, 50, quiet);
    let cycles = 0;
    const fatal: string[] = [];
    const stopLoop = startPollLoop({
      tracker,
      log: quiet,
      intervalMs: () => 5,
      cycle: async (t) => {
        cycles += 1;
        await t.stage("write-snapshots", { timeoutMs: 50 }, () => new Promise(() => {}));
      },
    });
    const stopWatchdog = startWatchdog({
      tracker,
      log: quiet,
      everyMs: 20,
      onFatal: (reason) => fatal.push(reason),
    });
    await waitFor(() => fatal.length > 0);
    await Bun.sleep(100);
    stopWatchdog();
    stopLoop();

    expect(fatal).toHaveLength(1);
    expect(fatal[0]).toContain('stage "write-snapshots"');
    expect(cycles).toBe(1);
    expect(tracker.snapshot().stage).toBe("write-snapshots");
  });

  test("watchdog also catches a hang during startup, before the first cycle", async () => {
    const tracker = new IngestTracker(undefined, 30, quiet);
    const fatal: string[] = [];
    const stop = startWatchdog({ tracker, log: quiet, everyMs: 20, onFatal: (r) => fatal.push(r) });
    void tracker
      .stage("startup:static-refresh", { timeoutMs: 30 }, () => new Promise(() => {}))
      .catch(() => {});
    await waitFor(() => fatal.length > 0);
    stop();
    expect(fatal[0]).toContain("startup:static-refresh");
    expect(tracker.snapshot().phase).toBe("starting");
  });

  test("a long night interval is not mistaken for a hang", () => {
    let now = 0;
    const tracker = new IngestTracker({ now: () => now }, 5_000, quiet);
    tracker.beginCycle();
    tracker.endCycle();
    tracker.scheduleIdle(60_000);
    now = 60_000 + 59_000;
    expect(tracker.wedgedReason(60_000)).toBeNull();
    now = 60_000 + 61_000;
    expect(tracker.wedgedReason(60_000)).toContain("overdue");
  });
});
