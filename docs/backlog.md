# Backlog

## Web
- Stop panel → live arrivals: remove the technical vehicle id (`#365`) from each row.
  Consider showing the fleet number (`label`) instead, or nothing.

## Predictions (see docs/predictions.md)
- Long-horizon live ETA drifts. 20–45 min ahead is within ±2 min only ~46% of
  the time, and biased: the bus comes ~80 s later than we say. Ideas:
  - correct by the bias per horizon, measured from `/api/analytics/eta-accuracy`;
  - use p50 of the whole remaining run (from history of full runs) instead of
    summing per-segment medians, which do not add up to the median of the sum;
  - show a range ("12–16 min") instead of one number past ~15 min.
- Terminal departures for headway routes (tram 9, 3, 28...): only "waiting N
  min" for now. Could estimate from the usual dwell at the terminal, or from
  the gap to the previous departure.
- Vehicles without `trip_id` (~37 at a sample) get no ETA. Could infer the
  trip from route + position + direction of travel.

## Android
- Direction filter ("Both ways / Way / Roundway") was removed on Android and web: raw GTFS
  `direction_id` meant nothing to riders. Maybe bring it back for a single
  selected route, labelled by the real terminals ("→ Tătărași" / "→ Copou",
  from `trip_headsign`).
