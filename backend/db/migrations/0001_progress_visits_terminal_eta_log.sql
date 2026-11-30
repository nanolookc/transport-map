ALTER TABLE "stop_visits" ADD COLUMN IF NOT EXISTS "method" text DEFAULT 'zone' NOT NULL;
--> statement-breakpoint
ALTER TABLE "vehicle_live_states" ADD COLUMN IF NOT EXISTS "status_since" timestamp with time zone;
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "eta_predictions" (
	"id" bigserial PRIMARY KEY NOT NULL,
	"predicted_at" timestamp with time zone NOT NULL,
	"vehicle_id" integer NOT NULL,
	"route_id" integer NOT NULL,
	"direction_id" integer NOT NULL,
	"trip_id" text NOT NULL,
	"stop_id" integer NOT NULL,
	"stop_sequence" integer NOT NULL,
	"stops_ahead" integer NOT NULL,
	"eta_seconds" integer NOT NULL,
	"predicted_arrival_at" timestamp with time zone NOT NULL,
	"vehicle_status" text NOT NULL,
	"confidence" text NOT NULL,
	"method" text NOT NULL,
	"estimated_segments" integer NOT NULL
);
--> statement-breakpoint
CREATE INDEX IF NOT EXISTS "eta_predictions_predicted_at_idx" ON "eta_predictions" USING btree ("predicted_at");
--> statement-breakpoint
CREATE INDEX IF NOT EXISTS "eta_predictions_match_idx" ON "eta_predictions" USING btree ("vehicle_id","trip_id","stop_id");
