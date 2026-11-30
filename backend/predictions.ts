type Alignment = Array<[templateIndex: number, dayIndex: number]>;

const median = (values: number[]) => {
  if (values.length === 0) return null;
  const sorted = values.slice().sort((a, b) => a - b);
  const middle = (sorted.length - 1) / 2;
  const lower = Math.floor(middle);
  const upper = Math.ceil(middle);
  return lower === upper
    ? sorted[lower]!
    : (sorted[lower]! + sorted[upper]!) / 2;
};

const gapPenalty = (template: number[], values: number[]) => {
  const headways = [template, values].flatMap((day) =>
    day.slice(1).map((value, index) => value - day[index]!).filter((value) => value > 0),
  );
  const typicalHeadway = median(headways) ?? 15;
  return Math.max(3, Math.min(30, typicalHeadway * 0.75));
};

const alignDay = (
  template: number[],
  values: number[],
  offset: number,
): Alignment => {
  const penalty = gapPenalty(template, values);
  const scores = Array.from({ length: template.length + 1 }, () =>
    Array<number>(values.length + 1).fill(0),
  );
  const steps = Array.from({ length: template.length + 1 }, () =>
    Array<"match" | "skipTemplate" | "skipDay" | null>(
      values.length + 1,
    ).fill(null),
  );

  for (let index = 1; index <= template.length; index += 1) {
    scores[index]![0] = scores[index - 1]![0] + penalty;
    steps[index]![0] = "skipTemplate";
  }
  for (let index = 1; index <= values.length; index += 1) {
    scores[0]![index] = scores[0]![index - 1] + penalty;
    steps[0]![index] = "skipDay";
  }

  for (let templateIndex = 1; templateIndex <= template.length; templateIndex += 1) {
    for (let dayIndex = 1; dayIndex <= values.length; dayIndex += 1) {
      const match =
        scores[templateIndex - 1]![dayIndex - 1] +
        Math.abs(
          (values[dayIndex - 1]! - template[templateIndex - 1]!) - offset,
        );
      const skipTemplate = scores[templateIndex - 1]![dayIndex] + penalty;
      const skipDay = scores[templateIndex]![dayIndex - 1] + penalty;
      const best = Math.min(match, skipTemplate, skipDay);
      scores[templateIndex]![dayIndex] = best;
      steps[templateIndex]![dayIndex] =
        best === match
          ? "match"
          : best === skipTemplate
            ? "skipTemplate"
            : "skipDay";
    }
  }

  const matches: Alignment = [];
  let templateIndex = template.length;
  let dayIndex = values.length;
  while (templateIndex > 0 || dayIndex > 0) {
    const step = steps[templateIndex]![dayIndex];
    if (step === "match") {
      matches.push([templateIndex - 1, dayIndex - 1]);
      templateIndex -= 1;
      dayIndex -= 1;
    } else if (step === "skipTemplate") {
      templateIndex -= 1;
    } else {
      dayIndex -= 1;
    }
  }
  return matches.reverse();
};

const chooseTemplateIndex = (days: number[][]) =>
  days.reduce(
    (bestIndex, values, index) =>
      values.length > days[bestIndex]!.length ? index : bestIndex,
    0,
  );

export type AlignedSlot = {
  /** Median minute of day across the aligned days. */
  minute: number;
  /** Minutes observed for this slot, one per day that had it. */
  samples: number[];
  /** Median absolute deviation of the samples, minutes. */
  spread: number;
};

/**
 * Align the same service across several days (runs can be missing on some
 * days) and return one slot per run with its usual time and how much it moves
 * from day to day. A small spread means the route keeps a fixed timetable.
 */
export const buildAlignedPredictionSlots = (dayValues: number[][]): AlignedSlot[] => {
  const days = dayValues
    .map((values) => values.filter(Number.isFinite).sort((a, b) => a - b))
    .filter((values) => values.length > 0);
  if (days.length === 0) return [];

  const templateIndex = chooseTemplateIndex(days);
  const template = days[templateIndex]!;
  const samplesBySlot = template.map((value) => [value]);

  days.forEach((values, index) => {
    if (index === templateIndex) return;
    const initialMatches = alignDay(template, values, 0);
    const offset = median(
      initialMatches.map(
        ([templateSlot, daySlot]) => values[daySlot]! - template[templateSlot]!,
      ),
    ) ?? 0;
    alignDay(template, values, offset).forEach(([templateSlot, daySlot]) => {
      samplesBySlot[templateSlot]?.push(values[daySlot]!);
    });
  });

  return samplesBySlot.flatMap((samples) => {
    const minute = median(samples);
    if (minute === null) return [];
    const spread = median(samples.map((value) => Math.abs(value - minute))) ?? 0;
    return [{ minute, samples, spread }];
  });
};

export const buildAlignedPredictionMinutes = (dayValues: number[][]) =>
  buildAlignedPredictionSlots(dayValues).map((slot) => slot.minute);

/**
 * Whether departures repeat at the same minutes day to day (fixed timetable,
 * e.g. 23, 501) rather than a frequent service whose minutes drift (tram 9).
 */
export const looksScheduled = (
  slots: AlignedSlot[],
  { minDays = 3, maxSpreadMinutes = 2.5, maxSpreadOfHeadway = 0.03 } = {},
) => {
  const measured = slots.filter((slot) => slot.samples.length >= minDays);
  if (measured.length < 3 || measured.length < slots.length / 2) return false;
  const spread = median(measured.map((slot) => slot.spread)) ?? Infinity;
  // Spread alone is not enough: aligning a frequent service snaps each day to
  // the nearest slot, so its spread looks small in minutes. Compare it with
  // the headway. On 30 days of weekday departures from the origin stop,
  // timetabled routes (23, 501, 50, 29, 101...) sit at 0.1-2.6% of headway,
  // frequent city routes (tram 9, 3, C-U, 28...) at 5-24%.
  const headway =
    median(slots.slice(1).map((slot, index) => slot.minute - slots[index]!.minute)) ?? 0;
  if (headway <= 0) return false;
  return spread <= maxSpreadMinutes && spread / headway <= maxSpreadOfHeadway;
};

/**
 * Usual departure minutes of a timetabled route: group departures from
 * several days that fall within `toleranceMinutes` of each other (at most one
 * per day) and keep the groups seen on at least half of the days.
 *
 * Template alignment (above) cannot add a run missing from its template day,
 * and then glues runs from other days onto a neighbouring slot (10:11 and
 * 10:48 became "10:32"). Timetabled runs repeat within a minute, so plain
 * clustering is exact for them.
 */
export const clusterDepartureMinutes = (
  dayValues: number[][],
  { toleranceMinutes = 3, minShareOfDays = 0.5 } = {},
): number[] => {
  const days = dayValues.filter((values) => values.length > 0);
  if (days.length === 0) return [];
  const points = days
    .flatMap((values, day) => values.filter(Number.isFinite).map((minute) => ({ minute, day })))
    .sort((a, b) => a.minute - b.minute);
  const minDays = Math.max(2, Math.ceil(days.length * minShareOfDays));
  const slots: number[] = [];
  let cluster: typeof points = [];
  const flush = () => {
    if (cluster.length >= minDays) slots.push(median(cluster.map((point) => point.minute))!);
    cluster = [];
  };
  points.forEach((point) => {
    if (
      cluster.length > 0 &&
      (point.minute - cluster[0]!.minute > toleranceMinutes ||
        cluster.some((other) => other.day === point.day))
    ) {
      flush();
    }
    cluster.push(point);
  });
  flush();
  return slots;
};
