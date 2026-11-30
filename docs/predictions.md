# Predictions

Two different things are called "prediction" in this app:

1. **Live ETA**: "bus 23 in 5 min" for a vehicle already driving towards the stop
   (`/api/live/stop/:stopId`, `computeStrictEtaToStop` in `backend/server.ts`).
2. **Timeline prediction**: hollow dots for "today" in the stop history chart,
   built from the same stop on previous matching days (`backend/predictions.ts`,
   `/api/analytics/stop/:stopId`).

## Route types (matters for timeline predictions, and for buses waiting at a terminal)

Iași routes come in two kinds and should be predicted differently:

1. **Fixed schedule**: few departures at set times, repeated day to day.
   Examples: 23, 501 and their "b" variants. History of the same weekday is a
   good predictor; a bus waiting at the terminal will most likely leave at the
   usual time.
2. **No fixed schedule (headway service)**: frequent vehicles, times drift
   (tram 9 and similar). Past times of day say little about today's exact
   minutes; what can be predicted is the gap between vehicles and live ETAs.

Nothing in the data marks which kind a route is, so it is measured
(`looksScheduled` in `backend/predictions.ts`): align the departures from the
origin stop over the last 4 matching days, take each run's day-to-day spread
(median abs deviation) and compare it with the headway. On 30 days of weekday
data timetabled routes (23, 501, 50, 29, 101...) sit at 0.1–2.6% of headway,
frequent city routes (tram 9, 3, C-U, 28...) at 5–24%. Threshold: spread ≤
2.5 min and ≤ 3% of headway. Spread alone is not enough: a frequent route's
spread looks small in minutes because every day snaps to the nearest slot.

## Live ETA

```
ETA = time to the next stop + Σ p50 travel time of each following stop-to-stop segment
```

- Time to the next stop: remaining distance / speed from the vehicle's last
  ~5 min of progress along the trip shape. If there is no usable speed
  (stopped at lights, too few samples) it uses the remaining share of the
  segment's usual time.
- Segment times come from `stop_segment_stats`: p50 of observed runs over 30
  days, bucketed by route, direction, segment, weekday/weekend and hour
  (Europe/Bucharest). A missing bucket falls back to the neighbouring hours,
  then the other day type (`SEGMENT_BUCKET_FALLBACK`). A segment with no
  history at all is bridged by its length at the trip's usual pace; such ETAs
  are marked `medium` confidence.
- Counted from the GPS fix time, not from our fetch: the source lags ~28 s
  (p50), ~55 s (p90).
- Bus waiting at the origin terminal (`waiting_at_terminal`):
  - fixed-schedule route: the vehicles waiting longest take the next usual
    departure slots (`assignTerminalDepartures`), and the ETA is that departure
    + segment times. `etaKind: "usual_departure"`, `departureAt`, confidence low;
  - headway route: no ETA, only `waitingSince` ("waiting 6 min").
- Observations are stop passes (see below) timed 60 m past the stop, so the
  ETA is to the bus leaving the stop, a little after the doors open.

## Stop passes (`stop_visits`)

Until 2026-11-30 a visit was recorded when a bus left a 60 m circle it had
entered at 50 m. At 15 s polling a bus that does not stop can cross a 100 m
circle between two fixes, so ~20% of stop-to-stop segments never got history
and 31 of 711 stops had no visits in a week.

Now (`backend/stop-passes.ts`, `method = 'progress'`): each fix is projected
onto the trip shape; a stop is passed when progress crosses stop + 60 m
between two fixes ≤ 3 min apart, time interpolated between them. Standing
still moves the anchor time forward, so a dwell is not smeared into the
pass. The final stop counts when the bus comes within 30 m of the shape end.
Radius detection (`method = 'zone'`) remains only for vehicles whose trip has
no shape.

### Measuring it

`bun --env-file=.env backend/scripts/eta-backtest.ts [--test-days 7] [--route 23]`

Trains segment stats on everything before the last N days and replays the
held-out runs: standing at each stop a bus just left, predict when it leaves
each later stop, compare with what happened. Read-only. It checks the segment
sum, not the first partial leg or GPS lag.

### Findings, 2026-11-30 (test on 7 days, ~240k segments)

| horizon   | prod before: coverage / p90 err / within 2 min | after fixes |
|-----------|-----------------------------------------------|-------------|
| 0–5 min   | 87% / 80 s / 96%                               | 98% / 62 s / 98% |
| 5–10 min  | 91% / 168 s / 82%                              | 99% / 121 s / 90% |
| 10–20 min | 93% / 305 s / 60%                              | 99.5% / 207 s / 72% |
| 20–45 min | 95% / 600 s / 35%                              | 99.7% / 396 s / 46% |

What was wrong:

- **Pods ran in UTC.** Stats are bucketed by Bucharest hour, the live lookup
  used the pod's hour: every ETA used the bucket 2 h off (3 h in summer). The
  same bug moved night polling (60 s) to 02:00–08:00 local, so the morning rush
  06:00–08:00 was polled 4× less often. Fixed with `TZ=Europe/Bucharest` in the
  backend image.
- Exact-bucket-or-nothing: no ETA whenever an hour bucket had < 5 samples.
- No ETA at all for vehicles stopped on route, or without a speed yet.
- ~20% of segments never observed (stop zone skipped between two fixes) broke
  every ETA past them.
- GPS lag was not subtracted (~30 s too long).

Live coverage on one sample (moving/stopped vehicles heading to a stop):
108 → 205 of 211 with an ETA.

Tried and rejected: scaling the remaining time by this bus's own pace on its
last 5 segments. Worse at every horizon (10–20 min p90 206 s → 282 s).

### Open problems / next steps

- Long horizons still drift: 20–45 min ahead is within 2 min only ~46% of the
  time and biased early (bus comes ~80 s later than said).
- Some vehicles report no `trip_id` (37 at one sample) and get no ETA.
- More in `docs/backlog.md`.

### Live accuracy

Every 10 min the worker logs the ETA it would show for each vehicle to the
1st, 3rd, 6th, 10th, 15th and 25th stop ahead (`eta_predictions`, kept 14
days). `GET /api/analytics/eta-accuracy?days=7[&routeId=]` joins them with the
stop passes that followed and reports, per method (`live`, `terminal_usual`)
and horizon: matched share, median/p90 |error|, bias (positive = bus came
earlier than said), within 1/2 min.
