import { expect, test } from "bun:test";
import { buildAlignedPredictionMinutes } from "./predictions";

test("keeps an irregular later arrival aligned after a missing observation", () => {
  const prediction = buildAlignedPredictionMinutes([
    [15 * 60 + 30, 15 * 60 + 45, 16 * 60 + 30],
    [15 * 60 + 32, 16 * 60 + 31],
    [15 * 60 + 31, 15 * 60 + 46, 16 * 60 + 31],
  ]);

  expect(prediction).toEqual([931, 945.5, 991]);
});

test("does not shift frequent arrivals after one missing point", () => {
  const prediction = buildAlignedPredictionMinutes([
    [540, 550, 560, 570],
    [541, 561, 571],
    [539, 549, 559, 569],
  ]);

  expect(prediction).toEqual([540, 549.5, 560, 570]);
});

import { buildAlignedPredictionSlots, looksScheduled } from "./predictions";

test("a timetabled route repeats its minutes and looks scheduled", () => {
  // Hourly departures at :32, within half a minute every day; one day misses a run.
  const day = (jitter: number[]) => [392, 452, 512, 572, 632].map((m, i) => m + (jitter[i] ?? 0));
  const slots = buildAlignedPredictionSlots([
    day([0, 0.5, 0, -0.5, 0]),
    day([0.3, 0, 0.2, 0, -0.2]),
    day([0, -0.4, 0, 0.3, 0]).filter((_, i) => i !== 2),
    day([-0.2, 0, 0.4, 0, 0.1]),
  ]);
  expect(slots.map((s) => Math.round(s.minute))).toEqual([392, 452, 512, 572, 632]);
  expect(looksScheduled(slots)).toBe(true);
});

test("a frequent service whose minutes drift does not look scheduled", () => {
  // Every ~6 min with the minutes wandering by a couple of minutes each day.
  const days = [0, 1, 2, 3].map((d) =>
    Array.from({ length: 40 }, (_, i) => 360 + i * 6 + ((i * 7 + d * 3) % 5) - 2),
  );
  expect(looksScheduled(buildAlignedPredictionSlots(days))).toBe(false);
});

import { clusterDepartureMinutes } from "./predictions";

test("usual departures keep runs missing from some days and do not merge neighbours", () => {
  // Route 401, Mondays: 10:16 every day, 10:11 once, 10:48 on two of four days.
  const t = (h: number, m: number) => h * 60 + m;
  const slots = clusterDepartureMinutes([
    [t(8, 46), t(10, 16)],
    [t(8, 46), t(10, 11), t(10, 16)],
    [t(8, 46), t(10, 16), t(10, 48)],
    [t(8, 47), t(10, 16), t(10, 48)],
  ]);
  expect(slots).toEqual([t(8, 46), t(10, 16), t(10, 48)]);
});
