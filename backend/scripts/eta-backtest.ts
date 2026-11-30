/**
 * Backtest the stop-to-stop part of the live ETA ("bus is on its way, N min").
 *
 * Live ETA = (distance to the next stop / current speed) + sum of historical
 * p50 travel times for each following stop-to-stop segment, bucketed by
 * route, direction, segment, weekday/weekend and hour. This script checks the
 * second part, which dominates anything more than one stop away.
 *
 * Train on segment runs before the split, test on the days after it: for every
 * observed run, stand at each stop the bus just left and predict when it
 * leaves each later stop, then compare with what it actually did.
 *
 * Read-only. Usage:
 *   bun --env-file=.env backend/scripts/eta-backtest.ts [--test-days 7] [--route 23]
 */
import { SQL } from "bun";

const args = new Map<string, string>();
for (let i = 2; i < Bun.argv.length; i += 2) args.set(Bun.argv[i]!.replace(/^--/, ""), Bun.argv[i + 1] ?? "");
const TEST_DAYS = Number(args.get("test-days") ?? 7);
const ONLY_ROUTE = args.get("route");
const MIN_SAMPLES = 5; // same as SEGMENT_STATS_MIN_SAMPLES
const MAX_HORIZON_S = 45 * 60;
const TZ = "Europe/Bucharest";

type Seg = {
  route: number;
  dir: number;
  trip: string;
  vehicle: number;
  from: number;
  to: number;
  fromSeq: number;
  toSeq: number;
  dep: number; // ms, bus left `from`
  arr: number; // ms, bus left `to`
  travel: number; // s
};

const sql = new SQL({ url: process.env.DATABASE_URL!, max: 1 });
await sql.unsafe("set default_transaction_read_only = on");
const routeNames = new Map<number, string>(
  (await sql`select route_id, route_short_name from routes`).map((r: any) => [r.route_id, r.route_short_name]),
);
const rows: any[] = await sql.unsafe(`
  select route_id, direction_id, trip_id, vehicle_id, from_stop_id, to_stop_id,
         from_stop_sequence, to_stop_sequence,
         extract(epoch from departed_at) * 1000 as dep,
         extract(epoch from arrived_at) * 1000 as arr, travel_seconds
  from stop_segment_travel_times
  ${ONLY_ROUTE ? `where route_id = (select route_id from routes where route_short_name = '${ONLY_ROUTE.replace(/'/g, "")}' limit 1)` : ""}
`);
await sql.close();
const segs: Seg[] = rows.map((r) => ({
  route: r.route_id,
  dir: r.direction_id,
  trip: r.trip_id,
  vehicle: r.vehicle_id,
  from: r.from_stop_id,
  to: r.to_stop_id,
  fromSeq: r.from_stop_sequence,
  toSeq: r.to_stop_sequence,
  dep: Number(r.dep),
  arr: Number(r.arr),
  travel: r.travel_seconds,
}));
const maxDep = segs.reduce((m, s) => Math.max(m, s.dep), 0);
const split = maxDep - TEST_DAYS * 86_400_000;

// --- time buckets -----------------------------------------------------------
const localFmt = new Intl.DateTimeFormat("en-GB", { timeZone: TZ, hour: "2-digit", hourCycle: "h23", weekday: "short" });
const bucketCache = new Map<number, { hour: number; weekend: boolean }>();
const localBucket = (ms: number) => {
  const key = Math.floor(ms / 3_600_000);
  let v = bucketCache.get(key);
  if (!v) {
    const parts = localFmt.formatToParts(new Date(key * 3_600_000 + 1));
    const wd = parts.find((p) => p.type === "weekday")!.value;
    v = { hour: Number(parts.find((p) => p.type === "hour")!.value), weekend: wd === "Sat" || wd === "Sun" };
    bucketCache.set(key, v);
  }
  return v;
};
const utcBucket = (ms: number) => {
  const d = new Date(ms);
  return { hour: d.getUTCHours(), weekend: d.getUTCDay() === 0 || d.getUTCDay() === 6 };
};

// --- training ---------------------------------------------------------------
const pct = (sorted: number[], p: number) => {
  const idx = (sorted.length - 1) * p;
  const lo = Math.floor(idx);
  const hi = Math.ceil(idx);
  return sorted[lo]! + (sorted[hi]! - sorted[lo]!) * (idx - lo);
};
const segKey = (s: { route: number; dir: number; from: number; to: number }) => `${s.route}|${s.dir}|${s.from}|${s.to}`;
const train = segs.filter((s) => s.dep < split);
const test = segs.filter((s) => s.dep >= split);

// Stats are trained with the SQL's (correct, Bucharest) buckets in every variant;
// variants differ in how the live side looks them up, as in production.
const byBucket = new Map<string, number[]>();
for (const s of train) {
  const b = localBucket(s.dep);
  const k = segKey(s);
  const push = (m: Map<string, number[]>, key: string) => (m.get(key) ?? m.set(key, []).get(key)!).push(s.travel);
  push(byBucket, `${k}|${b.weekend ? "we" : "wd"}|${b.hour}`);
}
const p50 = new Map<string, number>();
for (const m of [byBucket])
  for (const [k, v] of m) if (v.length >= MIN_SAMPLES) p50.set(k, pct(v.sort((a, b) => a - b), 0.5));

type Lookup = (s: Seg, at: number) => number | null;
const strict =
  (bucket: (ms: number) => { hour: number; weekend: boolean }): Lookup =>
  (s, at) => {
    const b = bucket(at);
    return p50.get(`${segKey(s)}|${b.weekend ? "we" : "wd"}|${b.hour}`) ?? null;
  };
// Mirrors SEGMENT_BUCKET_FALLBACK in server.ts.
const FALLBACK: Array<[number, boolean]> = [
  [0, false], [-1, false], [1, false], [0, true], [-1, true], [1, true], [-2, false], [2, false],
];
const withFallback: Lookup = (s, at) => {
  const b = localBucket(at);
  const k = segKey(s);
  for (const [dh, other] of FALLBACK) {
    const weekend = other ? !b.weekend : b.weekend;
    const v = p50.get(`${k}|${weekend ? "we" : "wd"}|${(b.hour + dh + 24) % 24}`);
    if (v != null) return v;
  }
  return null;
};
const variants: Record<string, Lookup> = {
  "prod now (UTC hour lookup)": strict(utcBucket),
  "Bucharest hour lookup": strict(localBucket),
  "Bucharest + fallback buckets": withFallback,
};
// Tried and rejected (2026-11-30): scaling the sum by this bus's pace on its
// last 5 segments vs history made every horizon worse (10-20 min p90 206s ->
// 282s). Per-segment noise outweighs any persistent "slow bus" signal.

// --- test runs --------------------------------------------------------------
// Chain consecutive segments of the same vehicle on the same trip into runs.
test.sort((a, b) => a.vehicle - b.vehicle || a.trip.localeCompare(b.trip) || a.dep - b.dep);
const runs: Seg[][] = [];
for (const s of test) {
  const run = runs[runs.length - 1];
  const prev = run?.[run.length - 1];
  if (prev && prev.vehicle === s.vehicle && prev.trip === s.trip && prev.toSeq === s.fromSeq && prev.arr === s.dep) run!.push(s);
  else runs.push([s]);
}

type Acc = { n: number; covered: number; errs: number[] };
const HORIZONS = [
  [0, 5],
  [5, 10],
  [10, 20],
  [20, 45],
] as const;
const results = new Map<string, Map<string, Acc>>();
const perRoute = new Map<string, Map<number, Acc>>();
const acc = (m: Map<any, Acc>, k: any) => m.get(k) ?? m.set(k, { n: 0, covered: 0, errs: [] }).get(k)!;

for (const [name, lookup] of Object.entries(variants)) {
  const byH = new Map<string, Acc>();
  const byR = new Map<number, Acc>();
  results.set(name, byH);
  perRoute.set(name, byR);
  for (const run of runs) {
    for (let i = 0; i < run.length; i += 1) {
      const t0 = run[i]!.dep;
      let eta = 0;
      let ok = true;
      for (let j = i; j < run.length; j += 1) {
        const actual = (run[j]!.arr - t0) / 1000;
        if (actual > MAX_HORIZON_S) break;
        const v = ok ? lookup(run[j]!, t0 + eta * 1000) : null;
        if (v == null) ok = false;
        else eta += v;
        const h = HORIZONS.find(([lo, hi]) => actual >= lo * 60 && actual < hi * 60);
        if (!h) continue;
        for (const a of [acc(byH, `${h[0]}-${h[1]} min`), acc(byR, run[0]!.route)]) {
          a.n += 1;
          if (ok) {
            a.covered += 1;
            a.errs.push(eta - actual); // >0: we said later than it came (rider risks missing it)
          }
        }
      }
    }
  }
}

const fmt = (a: Acc) => {
  const abs = a.errs.map(Math.abs).sort((x, y) => x - y);
  const signed = [...a.errs].sort((x, y) => x - y);
  const within = (s: number) => (abs.filter((e) => e <= s).length / Math.max(1, abs.length)) * 100;
  const tooLate = (a.errs.filter((e) => e > 60).length / Math.max(1, a.errs.length)) * 100;
  return {
    predictions: a.n,
    "coverage %": +((a.covered / Math.max(1, a.n)) * 100).toFixed(1),
    "median |err| s": abs.length ? Math.round(pct(abs, 0.5)) : null,
    "p90 |err| s": abs.length ? Math.round(pct(abs, 0.9)) : null,
    "bias s": signed.length ? Math.round(pct(signed, 0.5)) : null,
    "within 1 min %": +within(60).toFixed(1),
    "within 2 min %": +within(120).toFixed(1),
    "bus came >1 min early %": +tooLate.toFixed(1),
  };
};

console.log(
  `train: ${train.length} segments before ${new Date(split).toISOString()}, test: ${test.length} segments in ${runs.length} runs (${TEST_DAYS} days)`,
);
for (const [name, byH] of results) {
  console.log(`\n== ${name}`);
  console.table(Object.fromEntries([...byH].sort().map(([k, a]) => [k, fmt(a)])));
}
const best = "Bucharest + fallback buckets";
console.log(`\n== per route, ${best} (worst p90 first)`);
const routeRows = [...perRoute.get(best)!]
  .filter(([, a]) => a.errs.length >= 200)
  .map(([r, a]) => [routeNames.get(r) ?? String(r), fmt(a)] as const)
  .sort((a, b) => (b[1]["p90 |err| s"] ?? 0) - (a[1]["p90 |err| s"] ?? 0));
console.table(Object.fromEntries(routeRows));
