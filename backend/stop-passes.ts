/**
 * Progress-based stop passes.
 *
 * Every fix is projected onto the trip shape ("metres from the start of the
 * trip"). A stop is passed when that progress crosses the stop (+ offset)
 * between two fixes; the time is interpolated between them. Unlike a radius
 * around the stop, this cannot miss a stop the bus drove past between two 15s
 * fixes.
 */

export type StopPassAnchor = { tripId: string; progressMeters: number; atMs: number };

export type StopOnShape = { stopId: number; shapeDistanceMeters: number };

export type StopPassOptions = {
  /** Count a pass this far past the stop (lines up with leaving a 60m circle). */
  offsetMeters: number;
  /** Interpolate only between fixes this close in time. */
  maxGapMs: number;
  /** Faster than this between two fixes is a projection jump, not driving. */
  maxSpeedMps: number;
};

export const DEFAULT_STOP_PASS_OPTIONS: StopPassOptions = {
  offsetMeters: 60,
  maxGapMs: 3 * 60 * 1000,
  maxSpeedMps: 16,
};

/**
 * Feed one fix of one vehicle. Updates `anchors` and returns the stops passed
 * since the previous fix, with interpolated times.
 */
export const advanceStopPasses = (
  anchors: Map<number, StopPassAnchor>,
  fix: { vehicleId: number; tripId: string; progressMeters: number; atMs: number },
  stops: StopOnShape[],
  shapeLengthMeters: number,
  options: StopPassOptions = DEFAULT_STOP_PASS_OPTIONS,
): Array<{ stopId: number; atMs: number }> => {
  const { vehicleId, tripId, progressMeters, atMs } = fix;
  const anchor = anchors.get(vehicleId);
  const restart = () => anchors.set(vehicleId, { tripId, progressMeters, atMs });
  if (!anchor || anchor.tripId !== tripId) {
    restart();
    return [];
  }
  if (atMs <= anchor.atMs) return [];
  const elapsedMs = atMs - anchor.atMs;
  const advanced = progressMeters - anchor.progressMeters;
  if (
    elapsedMs > options.maxGapMs ||
    advanced > (options.maxSpeedMps * elapsedMs) / 1000 + 150
  ) {
    // Too long a gap to interpolate, or an implausible jump (loops in the
    // shape can snap the projection ahead): start over from here.
    restart();
    return [];
  }
  if (advanced <= 0) {
    // Standing still (or GPS jitter backwards): keep the furthest progress but
    // move the time on, so a later pass interpolates from the last moment the
    // bus was still here (e.g. after dwelling at the stop).
    anchor.atMs = atMs;
    return [];
  }
  const passes: Array<{ stopId: number; atMs: number }> = [];
  stops.forEach((stop) => {
    const passAt = Math.min(
      stop.shapeDistanceMeters + options.offsetMeters,
      // The final stop sits at the end of the shape: coming within 30m of
      // the end counts as reaching it.
      shapeLengthMeters - 30,
    );
    if (passAt <= anchor.progressMeters || passAt > progressMeters) return;
    const share = (passAt - anchor.progressMeters) / advanced;
    passes.push({ stopId: stop.stopId, atMs: Math.round(anchor.atMs + share * elapsedMs) });
  });
  restart();
  return passes;
};
