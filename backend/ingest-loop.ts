/**
 * Single-flight polling loop with per-stage deadlines and a watchdog.
 *
 * Incident 2026-11-30: after network work on PostgreSQL the vehicle loop stopped
 * without logging anything. A query on a connection whose network path silently
 * died never settles (Bun SQL has no query timeout, the kernel keepalive is ~2h),
 * and the loop only rescheduled itself from `finally`, so one stuck await froze
 * ingestion until the pod was recreated.
 *
 * Every await in a cycle now runs as a named stage with a deadline. On deadline
 * the stage's `cancel` must make the underlying operation settle (abort a fetch,
 * close the DB pool). The loop waits for that before moving on, so the next
 * cycle never overlaps a write that is still in flight. If the operation does
 * not settle even after cancelling, or anything else wedges the loop, the
 * watchdog calls `onFatal` (process exit: the container restarts clean).
 */

export class StageTimeoutError extends Error {
  constructor(
    readonly stage: string,
    readonly timeoutMs: number,
  ) {
    super(`Stage "${stage}" timed out after ${timeoutMs}ms`);
    this.name = "StageTimeoutError";
  }
}

export type StageOptions = {
  timeoutMs: number;
  /** Make the timed-out operation settle (abort, close the pool). */
  cancel?: () => unknown | Promise<unknown>;
};

export type IngestDiagnostics = {
  startedAt: string;
  phase: "starting" | "running" | "idle";
  stage: string | null;
  stageStartedAt: string | null;
  stageElapsedMs: number | null;
  cycle: number;
  nextRunAt: string | null;
  lastCycleStartedAt: string | null;
  lastCycleOkAt: string | null;
  lastCycleDurationMs: number | null;
  lastStageDurationsMs: Record<string, number>;
  lastErrorAt: string | null;
  lastErrorStage: string | null;
  lastError: string | null;
  consecutiveFailures: number;
  timeouts: number;
  recoveries: number;
};

type Clock = { now: () => number };

const iso = (ms: number | null) => (ms == null ? null : new Date(ms).toISOString());

export class IngestTracker {
  private readonly startedAtMs: number;
  phase: IngestDiagnostics["phase"] = "starting";
  currentStage: string | null = null;
  stageStartedAtMs: number | null = null;
  /** Deadline (incl. cancel grace) after which the watchdog gives up. */
  stageHardDeadlineMs: number | null = null;
  cycle = 0;
  nextRunAtMs: number | null = null;
  lastCycleStartedAtMs: number | null = null;
  lastCycleOkAtMs: number | null = null;
  lastCycleDurationMs: number | null = null;
  lastStageDurationsMs: Record<string, number> = {};
  private currentStageDurationsMs: Record<string, number> = {};
  lastErrorAtMs: number | null = null;
  lastErrorStage: string | null = null;
  lastError: string | null = null;
  consecutiveFailures = 0;
  timeouts = 0;
  recoveries = 0;

  constructor(
    private readonly clock: Clock = { now: () => Date.now() },
    /** How long a cancelled operation gets to settle before we call it wedged. */
    readonly cancelGraceMs = 5_000,
    private readonly log: Pick<Console, "info" | "warn" | "error"> = console,
  ) {
    this.startedAtMs = clock.now();
  }

  /**
   * Run one awaited step under a deadline. Throws StageTimeoutError on deadline
   * after the operation has settled (or the grace expired).
   */
  async stage<T>(
    name: string,
    options: StageOptions,
    run: (signal: AbortSignal) => Promise<T>,
  ): Promise<T> {
    const started = this.clock.now();
    this.currentStage = name;
    this.stageStartedAtMs = started;
    this.stageHardDeadlineMs = started + options.timeoutMs + this.cancelGraceMs;
    const controller = new AbortController();
    const operation = run(controller.signal);
    // Never let a late rejection surface as an unhandled rejection.
    operation.catch(() => undefined);

    let timer: ReturnType<typeof setTimeout> | undefined;
    const deadline = new Promise<"timeout">((resolve) => {
      timer = setTimeout(() => resolve("timeout"), options.timeoutMs);
    });
    try {
      const outcome = await Promise.race([
        operation.then((value) => ({ value })),
        deadline,
      ]);
      if (outcome !== "timeout") return outcome.value;

      this.timeouts += 1;
      this.log.error("Ingest stage timed out, cancelling", {
        stage: name,
        timeoutMs: options.timeoutMs,
        cycle: this.cycle,
      });
      controller.abort(new StageTimeoutError(name, options.timeoutMs));
      await options.cancel?.();
      const settled = await Promise.race([
        operation.then(
          () => true,
          () => true,
        ),
        new Promise<false>((resolve) =>
          setTimeout(() => resolve(false), this.cancelGraceMs),
        ),
      ]);
      if (settled) {
        this.recoveries += 1;
        this.log.warn("Ingest stage cancelled", { stage: name });
      }
      // If it did not settle the watchdog sees stageHardDeadlineMs pass; keep
      // the stage marked as active so nothing new starts on top of it.
      else await new Promise<never>(() => undefined);
      throw new StageTimeoutError(name, options.timeoutMs);
    } finally {
      clearTimeout(timer);
      this.currentStageDurationsMs[name] = this.clock.now() - started;
      this.currentStage = null;
      this.stageStartedAtMs = null;
      this.stageHardDeadlineMs = null;
    }
  }

  beginCycle() {
    this.cycle += 1;
    this.phase = "running";
    this.nextRunAtMs = null;
    this.lastCycleStartedAtMs = this.clock.now();
    this.currentStageDurationsMs = {};
  }

  endCycle(error?: unknown) {
    const now = this.clock.now();
    this.lastCycleDurationMs =
      this.lastCycleStartedAtMs == null ? null : now - this.lastCycleStartedAtMs;
    this.lastStageDurationsMs = this.currentStageDurationsMs;
    if (error === undefined) {
      this.lastCycleOkAtMs = now;
      this.consecutiveFailures = 0;
      return;
    }
    this.consecutiveFailures += 1;
    this.lastErrorAtMs = now;
    this.lastErrorStage =
      error instanceof StageTimeoutError ? error.stage : this.lastFailedStage();
    this.lastError = error instanceof Error ? error.message : String(error);
  }

  private lastFailedStage() {
    const names = Object.keys(this.currentStageDurationsMs);
    return names[names.length - 1] ?? null;
  }

  scheduleIdle(nextRunAtMs: number) {
    this.phase = "idle";
    this.nextRunAtMs = nextRunAtMs;
  }

  /** Reason the loop is wedged beyond recovery, or null when healthy. */
  wedgedReason(idleSlackMs: number): string | null {
    const now = this.clock.now();
    if (this.stageHardDeadlineMs != null && now > this.stageHardDeadlineMs) {
      return `stage "${this.currentStage}" still pending ${now - (this.stageStartedAtMs ?? now)}ms after cancel`;
    }
    if (this.phase === "idle" && this.nextRunAtMs != null && now > this.nextRunAtMs + idleSlackMs) {
      return `next cycle overdue by ${now - this.nextRunAtMs}ms`;
    }
    return null;
  }

  snapshot(): IngestDiagnostics {
    const now = this.clock.now();
    return {
      startedAt: iso(this.startedAtMs)!,
      phase: this.phase,
      stage: this.currentStage,
      stageStartedAt: iso(this.stageStartedAtMs),
      stageElapsedMs: this.stageStartedAtMs == null ? null : now - this.stageStartedAtMs,
      cycle: this.cycle,
      nextRunAt: iso(this.nextRunAtMs),
      lastCycleStartedAt: iso(this.lastCycleStartedAtMs),
      lastCycleOkAt: iso(this.lastCycleOkAtMs),
      lastCycleDurationMs: this.lastCycleDurationMs,
      lastStageDurationsMs: this.lastStageDurationsMs,
      lastErrorAt: iso(this.lastErrorAtMs),
      lastErrorStage: this.lastErrorStage,
      lastError: this.lastError,
      consecutiveFailures: this.consecutiveFailures,
      timeouts: this.timeouts,
      recoveries: this.recoveries,
    };
  }
}

export type WatchdogOptions = {
  tracker: IngestTracker;
  /** Called once when the loop cannot recover in-process. */
  onFatal: (reason: string) => void;
  everyMs?: number;
  /** Extra time an idle loop may overrun its timer before it counts as wedged. */
  idleSlackMs?: number;
  log?: Pick<Console, "info" | "warn" | "error">;
};

/**
 * Last resort for anything the stage deadlines cannot unstick. Start it before
 * the worker's startup work so a hang there is caught too.
 */
export const startWatchdog = (options: WatchdogOptions) => {
  const log = options.log ?? console;
  let fired = false;
  const timer = setInterval(() => {
    if (fired) return;
    const reason = options.tracker.wedgedReason(options.idleSlackMs ?? 60_000);
    if (!reason) return;
    fired = true;
    log.error("Ingest loop wedged, giving up", {
      reason,
      diagnostics: options.tracker.snapshot(),
    });
    options.onFatal(reason);
  }, options.everyMs ?? 5_000);
  return () => clearInterval(timer);
};

export type PollLoopOptions = {
  tracker: IngestTracker;
  cycle: (tracker: IngestTracker) => Promise<void>;
  intervalMs: () => number;
  log?: Pick<Console, "info" | "warn" | "error">;
};

/**
 * Start the loop. Cycles never overlap: the next one is scheduled only after
 * the previous one settled. Returns a stop function (used by tests).
 */
export const startPollLoop = (options: PollLoopOptions) => {
  const { tracker, cycle, intervalMs } = options;
  const log = options.log ?? console;
  let stopped = false;
  let timer: ReturnType<typeof setTimeout> | undefined;

  const run = async () => {
    if (stopped) return;
    tracker.beginCycle();
    try {
      await cycle(tracker);
      tracker.endCycle();
    } catch (error) {
      tracker.endCycle(error);
      log.error("Vehicle poll failed", {
        cycle: tracker.cycle,
        stage: tracker.lastErrorStage,
        consecutiveFailures: tracker.consecutiveFailures,
        error,
      });
    }
    if (stopped) return;
    const delay = intervalMs();
    tracker.scheduleIdle(Date.now() + delay);
    timer = setTimeout(run, delay);
  };

  void run();

  return () => {
    stopped = true;
    clearTimeout(timer);
  };
};
