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

Nothing in the data marks which kind a route is yet. Likely signal: how
consistent the per-run times are across days for that stop (low spread = fixed
schedule).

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
- No ETA while the bus waits at the origin terminal: departure time is unknown
  (see route types above).
- Observations are stop **exits** (60 m hysteresis), so the ETA is to the bus
  leaving the stop zone, a little after the doors open.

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
- Stop detection by radius misses stops between 15 s fixes. Detecting a stop
  when the projected progress passes it would fill the missing segments at
  the source (also affects history/analytics).
- Buses waiting at the origin terminal (~30% of upcoming vehicles at a
  sample) get no ETA. For fixed-schedule routes the usual departure time
  could fill it.
- Some vehicles report no `trip_id` (37 at one sample) and get no ETA.
- No continuous accuracy tracking: logging issued ETAs and joining them with
  `stop_visits` later would show real-world error including the first leg.
