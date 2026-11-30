import { expect, test } from "bun:test";
import { advanceStopPasses, type StopPassAnchor } from "./stop-passes";

const stops = [
  { stopId: 1, shapeDistanceMeters: 0 },
  { stopId: 2, shapeDistanceMeters: 400 },
  { stopId: 3, shapeDistanceMeters: 520 },
  { stopId: 4, shapeDistanceMeters: 2000 },
];
const feed = (anchors: Map<number, StopPassAnchor>, fixes: Array<[number, number, string?]>) =>
  fixes.flatMap(([atS, progressMeters, tripId = "t1"]) =>
    advanceStopPasses(anchors, { vehicleId: 7, tripId, progressMeters, atMs: atS * 1000 }, stops, 2010),
  );

test("a stop skipped between two fixes is still passed, at an interpolated time", () => {
  // 15s apart at ~13 m/s: neither fix is within 50m of stops 2 or 3.
  const passes = feed(new Map(), [
    [0, 300],
    [15, 500],
    [30, 700],
  ]);
  expect(passes.map((p) => p.stopId)).toEqual([2, 3]);
  expect(passes[0]!.atMs).toBe(12_000); // 460m: 160/200 of the way
  expect(passes[1]!.atMs).toBe(21_000); // 580m: 80/200 into the second gap
});

test("dwelling at a stop: the pass is timed from the last fix the bus stood still", () => {
  const passes = feed(new Map(), [
    [0, 395],
    [15, 400],
    [30, 398], // jitter back
    [45, 401],
    [60, 501],
  ]);
  expect(passes).toEqual([{ stopId: 2, atMs: 53_850 }]); // 460m: 59/100 of 401→501 after 45s
});

test("the origin terminal counts on departure, the final stop on arrival", () => {
  const passes = feed(new Map(), [
    [0, 5],
    [60, 5],
    [75, 150],
    [180, 1900],
    [195, 1985],
  ]);
  expect(passes.map((p) => p.stopId)).toEqual([1, 2, 3, 4]);
  expect(passes[0]!.atMs).toBe(65_690); // 65m: 60/145 of 5→150 after 60s
});

test("no pass across a long gap, a projection jump, or a trip change", () => {
  expect(feed(new Map(), [[0, 300], [600, 700]])).toEqual([]); // 10 min gap
  expect(feed(new Map(), [[0, 300], [15, 1900]])).toEqual([]); // 106 m/s
  expect(feed(new Map(), [[0, 300], [15, 500, "t2"]])).toEqual([]);
});

test("each stop is passed once", () => {
  const passes = feed(new Map(), [
    [0, 300],
    [15, 470],
    [30, 440], // jitter back over the pass point
    [45, 480],
    [60, 600],
  ]);
  expect(passes.map((p) => p.stopId)).toEqual([2, 3]);
});
