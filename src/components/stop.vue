<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { Button } from "@/components/ui/button";
import { BusFront, ChevronLeft, ChevronRight, MapPin } from "lucide-vue-next";
import { readableTextOn } from "@/lib/utils";
import {
    Tooltip,
    TooltipContent,
    TooltipProvider,
    TooltipTrigger,
} from "@/components/ui/tooltip";

type Stop = {
    stop_id: number;
    stop_name: string;
    stop_lat: number;
    stop_lon: number;
    location_type: number;
    stop_code: string;
};

type StopAnalytics = {
    stop: Stop;
    routes: Array<{
        routeId: number;
        routeShortName: string | null;
        routeLongName: string | null;
        routeColor: string | null;
    }>;
    days: Array<{
        date: string;
        isToday: boolean;
        points: Array<{
            routeId: number;
            timestamps: string[];
            predicted: boolean;
        }>;
    }>;
    window: {
        offset: number;
        canGoOlder: boolean;
        canGoNewer: boolean;
    };
};

type LiveStopArrivals = {
    fetchedAt: string | null;
    arrivals: Array<{
        vehicleId: number;
        routeId: number;
        routeShortName: string | null;
        routeLongName: string | null;
        routeColor: string | null;
        tripId: string;
        directionId: number;
        etaSeconds: number | null;
        arrivalAt: string | null;
        etaKind?: "live" | "usual_departure" | null;
        departureAt?: string | null;
        waitingSince?: string | null;
        distanceMeters: number | null;
        status:
            | "arriving"
            | "moving"
            | "stopped_on_route"
            | "waiting_at_terminal"
            | "arrived_terminal"
            | "off_route"
            | "stale"
            | "unknown";
        confidence: "high" | "medium" | "low";
        reason: string;
        vehicleTimestamp: string | null;
        fetchedAt: string;
    }>;
    diagnostics: {
        liveVehicles: number;
        candidateTrips: number;
        excludedPassedStop: number;
        excludedUnusableState: number;
    };
};

const props = defineProps<{
    stop: Stop;
    stopRouteLabels: string[];
    stopRouteIds: number[];
    tripCount: number;
    isStopAllActive: boolean;
    showAllRoutes: boolean;
    isRouteSelected: (routeId: number) => boolean;
    getRouteShortName: (routeId: number) => string;
    getRouteColor?: (routeId: number) => string;
    getStopLocationTypeLabel: (value: number) => string;
    onApplyStopRoutes: () => void;
    onToggleStopRoute: (routeId: number) => void;
    analytics: StopAnalytics | null;
    analyticsState: "idle" | "loading" | "error";
    analyticsError: string | null;
    onChangeAnalyticsOffset: (offset: number) => void;
    liveArrivals: LiveStopArrivals | null;
    liveArrivalsState: "idle" | "loading" | "error";
    liveArrivalsError: string | null;
    ensureVisibleColor?: (hex: string) => string;
}>();

const safeColor = (hex: string) =>
    props.ensureVisibleColor ? props.ensureVisibleColor(hex) : hex;

const routeChipColor = (routeId: number) =>
    props.getRouteColor?.(routeId) ?? "#1f2430";

const routeChipStyle = (routeId: number, active: boolean) => {
    if (!active) return undefined;
    const bg = routeChipColor(routeId);
    return { backgroundColor: bg, color: readableTextOn(bg), borderColor: bg };
};

const arrivalBadgeStyle = (arrival: { routeId: number; routeColor: string | null }) => {
    const bg = arrival.routeColor
        ? safeColor(arrival.routeColor.startsWith("#") ? arrival.routeColor : `#${arrival.routeColor}`)
        : routeChipColor(arrival.routeId);
    return { backgroundColor: bg, color: readableTextOn(bg) };
};

const confidenceLevel = (value: "high" | "medium" | "low") =>
    value === "high" ? 3 : value === "medium" ? 2 : 1;

const chartEl = ref<HTMLDivElement | null>(null);
const chartScrollEl = ref<HTMLDivElement | null>(null);
const chartHeight = ref(640);
const timelineZoom = ref(1);
const TIMELINE_BASE_HEIGHT = 1536;
const MIN_TIMELINE_ZOOM = 1;
const MAX_TIMELINE_ZOOM = 6;
let resizeObserver: ResizeObserver | null = null;
let analyticsStopIdForAutoScroll: number | null = null;

type TimelinePointer = { clientY: number };
type TimelinePoint = {
    key: string;
    dayIndex: number;
    dayLabel: string;
    minutes: number;
    timestamp: string;
    routeId: number;
    predicted: boolean;
    color: string;
};

const timelinePointers = new Map<number, TimelinePointer>();
const selectedTimelinePoint = ref<TimelinePoint | null>(null);
const displayedAnalytics = ref<StopAnalytics | null>(null);
let pinchState: {
    distance: number;
    zoom: number;
    anchorMinutes: number;
} | null = null;

const clamp = (value: number, min: number, max: number) =>
    Math.min(Math.max(value, min), max);

const getPinchPointers = () => {
    const pointers = [...timelinePointers.values()];
    if (pointers.length < 2 || !pointers[0] || !pointers[1]) return null;
    return [pointers[0], pointers[1]] as const;
};

const getPinchDistance = (pointers: readonly [TimelinePointer, TimelinePointer]) =>
    Math.abs(pointers[0].clientY - pointers[1].clientY);

const getPinchCenterY = (pointers: readonly [TimelinePointer, TimelinePointer]) =>
    (pointers[0].clientY + pointers[1].clientY) / 2;

const connectResizeObserver = (el: HTMLDivElement | null) => {
    resizeObserver?.disconnect();
    if (!el) return;
    chartHeight.value = el.getBoundingClientRect().height || chartHeight.value;
    resizeObserver = new ResizeObserver((entries) => {
        const entry = entries[0];
        if (!entry) return;
        chartHeight.value = entry.contentRect.height;
    });
    resizeObserver.observe(el);
};

watch(chartEl, (value) => {
    connectResizeObserver(value);
});

onMounted(() => {
    connectResizeObserver(chartEl.value);
});

onBeforeUnmount(() => {
    resizeObserver?.disconnect();
});

const scrollToNow = () => {
    if (!chartScrollEl.value) return;
    const now = new Date();
    const nowMinutes = now.getHours() * 60 + now.getMinutes() + now.getSeconds() / 60;
    const range = displayRange.value;
    const view = chartScrollEl.value;
    const maxScroll = view.scrollHeight - view.clientHeight;
    if (nowMinutes <= range.min) {
        view.scrollTop = 0;
        return;
    }
    if (nowMinutes >= range.max) {
        view.scrollTop = maxScroll;
        return;
    }
    const ratio = (nowMinutes - range.min) / range.span;
    view.scrollTop = Math.max(0, Math.min(maxScroll, maxScroll * ratio - 80));
};

watch(
    () => props.stop.stop_id,
    () => {
        selectedTimelinePoint.value = null;
        displayedAnalytics.value = null;
        analyticsStopIdForAutoScroll = null;
    },
);

watch(
    () => props.analytics,
    (value) => {
        if (!value) return;
        displayedAnalytics.value = value;
        if (analyticsStopIdForAutoScroll === props.stop.stop_id) return;
        analyticsStopIdForAutoScroll = props.stop.stop_id;
        selectedTimelinePoint.value = null;
        requestAnimationFrame(scrollToNow);
    },
);

const activeAnalytics = computed(() => props.analytics ?? displayedAnalytics.value);
const graphRoutes = computed(() => activeAnalytics.value?.routes ?? []);
const graphSelectedSet = computed(() => {
    if (props.showAllRoutes) {
        return new Set(props.stopRouteIds);
    }
    return new Set(
        props.stopRouteIds.filter((routeId) => props.isRouteSelected(routeId)),
    );
});

const graphDays = computed(() => activeAnalytics.value?.days ?? []);
const dayCount = computed(() => Math.max(graphDays.value.length, 1));
const routeColorMap = computed(() => {
    const map = new Map<number, string>();
    graphRoutes.value.forEach((route) => {
        if (route.routeColor) {
            map.set(route.routeId, route.routeColor);
        }
    });
    return map;
});

const graphPoints = computed(() => {
    const points: TimelinePoint[] = [];
    graphDays.value.forEach((day, dayIndex) => {
        day.points.forEach((group) => {
            if (!graphSelectedSet.value.has(group.routeId)) return;
            const rawColor = routeColorMap.value.get(group.routeId) ?? "#111111";
            const color = safeColor(rawColor);
            group.timestamps.forEach((timestamp, index) => {
                const minutes = timestampToMinutes(timestamp);
                points.push({
                    key: `${day.date}-${group.routeId}-${timestamp}-${index}`,
                    dayIndex,
                    dayLabel: day.isToday ? "Today" : day.date,
                    minutes,
                    timestamp,
                    routeId: group.routeId,
                    predicted: group.predicted,
                    color,
                });
            });
        });
    });
    return points;
});

const formatDayLabel = (value: string, isToday: boolean) => {
    if (isToday) return "Today";
    return value.slice(5);
};

const isWeekend = (value: string) => {
    const day = new Date(`${value}T00:00:00`).getDay();
    return day === 0 || day === 6;
};

const formatMinutes = (value: number) => {
    const hours = Math.floor(value / 60);
    const minutes = Math.round(value % 60);
    return `${String(hours).padStart(2, "0")}:${String(minutes).padStart(2, "0")}`;
};

const formatTimestamp = (isoString: string) => {
    const date = new Date(isoString);
    const hours = date.getHours();
    const minutes = date.getMinutes();
    return `${String(hours).padStart(2, "0")}:${String(minutes).padStart(2, "0")}`;
};

const timestampToMinutes = (isoString: string) => {
    const date = new Date(isoString);
    return date.getHours() * 60 + date.getMinutes() + date.getSeconds() / 60;
};

const displayRange = computed(() => {
    if (graphPoints.value.length === 0) {
        return { min: 0, max: 1440, span: 1440 };
    }
    const times = graphPoints.value.map((point) => point.minutes);
    const minValue = Math.min(...times);
    const maxValue = Math.max(...times);
    const min = Math.max(0, Math.floor((minValue - 60) / 15) * 15);
    const max = Math.min(1440, Math.ceil((maxValue + 60) / 15) * 15);
    const span = Math.max(1, max - min);
    return { min, max, span };
});

const chartStyle = computed(() => ({
    height: `${TIMELINE_BASE_HEIGHT * timelineZoom.value}px`,
}));

const getTimelineMinutesAt = (clientY: number) => {
    const chart = chartEl.value;
    if (!chart) return null;
    const rect = chart.getBoundingClientRect();
    if (rect.height === 0) return null;
    const ratio = clamp((clientY - rect.top) / rect.height, 0, 1);
    const range = displayRange.value;
    return range.min + ratio * range.span;
};

const beginPinch = () => {
    const pointers = getPinchPointers();
    if (!pointers) return;
    const anchorMinutes = getTimelineMinutesAt(getPinchCenterY(pointers));
    if (anchorMinutes === null) return;
    pinchState = {
        distance: Math.max(getPinchDistance(pointers), 1),
        zoom: timelineZoom.value,
        anchorMinutes,
    };
};

const updatePinch = () => {
    if (!pinchState) return;
    const pointers = getPinchPointers();
    if (!pointers) return;
    const distance = Math.max(getPinchDistance(pointers), 1);
    timelineZoom.value = clamp(
        pinchState.zoom * (distance / pinchState.distance),
        MIN_TIMELINE_ZOOM,
        MAX_TIMELINE_ZOOM,
    );

    const scroll = chartScrollEl.value;
    if (!scroll) return;
    const centerY = getPinchCenterY(pointers);
    const range = displayRange.value;
    const anchorRatio = (pinchState.anchorMinutes - range.min) / range.span;
    requestAnimationFrame(() => {
        const viewportY = centerY - scroll.getBoundingClientRect().top;
        const anchorY = anchorRatio * TIMELINE_BASE_HEIGHT * timelineZoom.value;
        scroll.scrollTop = clamp(
            anchorY - viewportY,
            0,
            scroll.scrollHeight - scroll.clientHeight,
        );
    });
};

const onTimelinePointerDown = (event: PointerEvent) => {
    if (event.pointerType === "mouse") return;
    if (event.currentTarget instanceof HTMLElement) {
        event.currentTarget.setPointerCapture(event.pointerId);
    }
    timelinePointers.set(event.pointerId, { clientY: event.clientY });
    if (timelinePointers.size === 2) beginPinch();
};

const onTimelinePointerMove = (event: PointerEvent) => {
    if (!timelinePointers.has(event.pointerId)) return;
    timelinePointers.set(event.pointerId, { clientY: event.clientY });
    if (!pinchState) return;
    if (event.cancelable) event.preventDefault();
    updatePinch();
};

const onTimelinePointerEnd = (event: PointerEvent) => {
    timelinePointers.delete(event.pointerId);
    if (timelinePointers.size < 2) pinchState = null;
};

const labelStepMinutes = computed(() => {
    const height = chartHeight.value;
    const span = displayRange.value.span;
    const per15 = height / (span / 15);
    if (per15 >= 8) return 15;
    const per30 = height / (span / 30);
    if (per30 >= 8) return 30;
    const per60 = height / (span / 60);
    if (per60 >= 8) return 60;
    return 120;
});

const timeLabels = computed(() => {
    const step = labelStepMinutes.value;
    const labels: Array<{ minutes: number; label: string }> = [];
    const range = displayRange.value;
    for (let value = range.min; value <= range.max; value += step) {
        labels.push({ minutes: value, label: formatMinutes(value) });
    }
    return labels;
});

const quarterTicks = computed(() => {
    if (labelStepMinutes.value <= 15) return [];
    const span = displayRange.value.span;
    const per15 = chartHeight.value / (span / 15);
    if (per15 < 4) return [];
    const values: number[] = [];
    const range = displayRange.value;
    for (let value = range.min; value <= range.max; value += 15) {
        values.push(value);
    }
    return values;
});

const pointStyle = (point: {
    dayIndex: number;
    minutes: number;
    timestamp: string;
    predicted: boolean;
    color: string;
}) => {
    const x = ((point.dayIndex + 0.5) / dayCount.value) * 100;
    const range = displayRange.value;
    const y = ((point.minutes - range.min) / range.span) * 100;
    return {
        left: `${x}%`,
        top: `${y}%`,
        backgroundColor: point.predicted ? "transparent" : point.color,
        borderColor: point.color,
    };
};

const nowLineStyle = computed(() => {
    const now = new Date();
    const nowMinutes = now.getHours() * 60 + now.getMinutes() + now.getSeconds() / 60;
    const range = displayRange.value;
    if (nowMinutes < range.min || nowMinutes > range.max) {
        return null;
    }
    const y = ((nowMinutes - range.min) / range.span) * 100;
    return { top: `${y}%` };
});

const formatPointLabel = (point: {
    timestamp: string;
    predicted: boolean;
}) =>
    point.predicted
        ? `Predicted ${formatTimestamp(point.timestamp)}`
        : formatTimestamp(point.timestamp);

const liveArrivalRows = computed(() => props.liveArrivals?.arrivals ?? []);

const formatEta = (
    seconds: number | null,
    status: string,
): { value: string; unit: string } | null => {
    if (status === "arriving") return { value: "Now", unit: "" };
    if (seconds === null) return null;
    if (seconds < 60) return { value: "<1", unit: "min" };
    const minutes = Math.max(1, Math.round(seconds / 60));
    if (minutes >= 60) {
        const h = Math.floor(minutes / 60);
        const m = minutes % 60;
        return { value: `${h}h${m ? ` ${m}` : ""}`, unit: m ? "min" : "" };
    }
    return { value: String(minutes), unit: "min" };
};

type ArrivalLike = {
    status: string;
    departureAt?: string | null;
    waitingSince?: string | null;
};

const clockTime = (iso: string) =>
    new Date(iso).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });

const formatArrivalStatus = (arrival: ArrivalLike) => {
    if (arrival.status === "waiting_at_terminal") {
        // Fixed-schedule routes: when it usually leaves. Others: how long it has waited.
        if (arrival.departureAt) return `At terminal · usually leaves ${clockTime(arrival.departureAt)}`;
        if (arrival.waitingSince) {
            const minutes = Math.max(0, Math.round((Date.now() - Date.parse(arrival.waitingSince)) / 60_000));
            return `At terminal · waiting ${minutes} min`;
        }
    }
    return formatLiveStatus(arrival.status);
};

const formatLiveStatus = (status: string) => {
    if (status === "waiting_at_terminal") return "Waiting at terminal";
    if (status === "arrived_terminal") return "At terminal";
    if (status === "stopped_on_route") return "Stopped";
    if (status === "moving") return "On the way";
    if (status === "arriving") return "Arriving";
    if (status === "off_route") return "Off route";
    if (status === "stale") return "Signal lost";
    const text = status.replace(/_/g, " ");
    return text.charAt(0).toUpperCase() + text.slice(1);
};

const formatDistance = (meters: number | null) => {
    if (meters === null) return "";
    if (meters < 1000) return `${meters} m`;
    return `${(meters / 1000).toFixed(1)} km`;
};

const formatFetchedAt = (value: string | null) => {
    if (!value) return "never";
    return formatTimestamp(value);
};
</script>

<template>
    <div>
        <!-- Header -->
        <header class="pr-10">
            <div
                class="flex items-center gap-1.5 text-[11px] font-semibold tracking-wider text-muted-foreground uppercase"
            >
                <MapPin class="size-3.5" />
                {{ getStopLocationTypeLabel(stop.location_type) }}
                <span v-if="stop.stop_code" class="tabular normal-case">· {{ stop.stop_code }}</span>
            </div>
            <h2 class="mt-1 text-xl leading-tight font-semibold tracking-tight text-foreground">
                {{ stop.stop_name }}
            </h2>
            <div
                class="tabular mt-1 text-xs text-muted-foreground"
                :title="`${stop.stop_lat.toFixed(5)}, ${stop.stop_lon.toFixed(5)}`"
            >
                {{ stopRouteIds.length }} {{ stopRouteIds.length === 1 ? "route" : "routes" }}
                · {{ tripCount }} scheduled trips
            </div>
        </header>

        <!-- Route chips -->
        <div v-if="stopRouteIds.length > 0" class="mt-4 flex flex-wrap gap-1.5">
            <button
                type="button"
                class="h-8 rounded-lg border px-3 text-xs font-semibold transition"
                :class="
                    isStopAllActive
                        ? 'border-primary bg-primary text-primary-foreground'
                        : 'border-border bg-transparent text-muted-foreground hover:text-foreground'
                "
                @click="onApplyStopRoutes"
            >
                All
            </button>
            <button
                v-for="routeId in stopRouteIds"
                :key="routeId"
                type="button"
                class="flex h-8 min-w-8 items-center justify-center gap-1.5 rounded-lg border px-2.5 text-xs font-bold transition"
                :class="
                    !showAllRoutes && isRouteSelected(routeId)
                        ? ''
                        : 'border-border bg-transparent text-foreground hover:bg-accent'
                "
                :style="routeChipStyle(routeId, !showAllRoutes && isRouteSelected(routeId))"
                :aria-pressed="!showAllRoutes && isRouteSelected(routeId)"
                @click="onToggleStopRoute(routeId)"
            >
                <span
                    v-if="!(!showAllRoutes && isRouteSelected(routeId))"
                    class="size-2 rounded-full"
                    :style="{ backgroundColor: routeChipColor(routeId) }"
                />
                {{ getRouteShortName(routeId) }}
            </button>
        </div>

        <!-- Live arrivals -->
        <section class="mt-6">
            <div class="flex items-center justify-between">
                <h3 class="flex items-center gap-2 text-sm font-semibold text-foreground">
                    <span
                        class="live-dot"
                        :class="{ 'is-error': liveArrivalsState === 'error' }"
                    />
                    Arriving
                </h3>
                <span class="tabular text-[11px] text-muted-foreground">
                    updated {{ formatFetchedAt(liveArrivals?.fetchedAt ?? null) }}
                </span>
            </div>

            <div class="mt-2.5">
                <div
                    v-if="liveArrivalsState === 'loading'"
                    class="divide-y divide-border overflow-hidden rounded-2xl border border-border bg-card"
                    aria-hidden="true"
                >
                    <div v-for="n in 3" :key="n" class="flex items-center gap-3 px-3 py-3">
                        <div class="size-9 animate-pulse rounded-lg bg-muted" />
                        <div class="flex-1 space-y-1.5">
                            <div class="h-3 w-24 animate-pulse rounded bg-muted" />
                            <div class="h-2.5 w-32 animate-pulse rounded bg-muted" />
                        </div>
                        <div class="h-5 w-10 animate-pulse rounded bg-muted" />
                    </div>
                </div>
                <div
                    v-else-if="liveArrivalsState === 'error'"
                    class="rounded-2xl border border-destructive/30 bg-destructive/5 px-4 py-3 text-xs text-destructive"
                >
                    {{ liveArrivalsError }}
                </div>
                <div
                    v-else-if="liveArrivalRows.length === 0"
                    class="flex flex-col items-center gap-2 rounded-2xl border border-dashed border-border px-4 py-6 text-center"
                >
                    <BusFront class="size-5 text-muted-foreground/60" />
                    <div class="text-xs text-muted-foreground">
                        No vehicles heading here right now
                    </div>
                </div>
                <ul
                    v-else
                    class="divide-y divide-border overflow-hidden rounded-2xl border border-border bg-card"
                >
                    <li
                        v-for="arrival in liveArrivalRows.slice(0, 8)"
                        :key="`${arrival.vehicleId}-${arrival.tripId}`"
                        class="flex items-center gap-3 px-3 py-2.5"
                    >
                        <div
                            class="grid h-9 min-w-9 shrink-0 place-items-center rounded-lg px-1.5 text-[13px] font-bold tracking-tight"
                            :style="arrivalBadgeStyle(arrival)"
                        >
                            {{ arrival.routeShortName ?? arrival.routeId }}
                        </div>
                        <div class="min-w-0 flex-1">
                            <div class="truncate text-[13px] font-medium text-foreground">
                                {{ formatArrivalStatus(arrival) }}
                            </div>
                            <div class="tabular truncate text-[11px] text-muted-foreground">
                                <span v-if="formatDistance(arrival.distanceMeters)">
                                    {{ formatDistance(arrival.distanceMeters) }} away ·
                                </span>
                                #{{ arrival.vehicleId }}
                            </div>
                        </div>
                        <div class="flex shrink-0 flex-col items-end gap-1">
                            <div
                                v-if="formatEta(arrival.etaSeconds, arrival.status)"
                                class="tabular leading-none"
                                :class="
                                    arrival.status === 'arriving'
                                        ? 'text-[var(--live)]'
                                        : 'text-foreground'
                                "
                            >
                                <span class="text-lg font-semibold tracking-tight">
                                    {{ formatEta(arrival.etaSeconds, arrival.status)!.value }}
                                </span>
                                <span
                                    v-if="formatEta(arrival.etaSeconds, arrival.status)!.unit"
                                    class="ml-0.5 text-[11px] font-medium text-muted-foreground"
                                >
                                    {{ formatEta(arrival.etaSeconds, arrival.status)!.unit }}
                                </span>
                            </div>
                            <div v-else class="text-lg leading-none font-semibold text-muted-foreground/50">
                                —
                            </div>
                            <div
                                class="flex items-end gap-0.5"
                                :title="`${arrival.confidence} confidence`"
                                :aria-label="`${arrival.confidence} confidence`"
                            >
                                <span
                                    v-for="bar in 3"
                                    :key="bar"
                                    class="w-1 rounded-full"
                                    :class="
                                        bar <= confidenceLevel(arrival.confidence)
                                            ? 'bg-foreground/50'
                                            : 'bg-foreground/12'
                                    "
                                    :style="{ height: `${3 + bar * 2}px` }"
                                />
                            </div>
                        </div>
                    </li>
                    <li
                        v-if="liveArrivalRows.length > 8"
                        class="px-3 py-2 text-center text-[11px] text-muted-foreground"
                    >
                        +{{ liveArrivalRows.length - 8 }} more vehicles
                    </li>
                </ul>
            </div>
        </section>

        <!-- Timeline -->
        <section class="mt-6">
            <div class="flex items-center justify-between">
                <div>
                    <h3 class="text-sm font-semibold text-foreground">History</h3>
                    <div class="text-[11px] text-muted-foreground">
                        When buses actually passed, by day
                    </div>
                </div>
                <div class="flex items-center gap-0.5" aria-label="Timeline date range">
                    <Button
                        variant="ghost"
                        size="icon"
                        class="size-8 rounded-lg"
                        :disabled="analyticsState === 'loading' || !activeAnalytics?.window.canGoOlder"
                        aria-label="Show one day earlier"
                        title="One day earlier"
                        @click="onChangeAnalyticsOffset((activeAnalytics?.window.offset ?? 0) + 1)"
                    >
                        <ChevronLeft class="size-4" />
                    </Button>
                    <Button
                        variant="ghost"
                        size="icon"
                        class="size-8 rounded-lg"
                        :disabled="analyticsState === 'loading' || !activeAnalytics?.window.canGoNewer"
                        aria-label="Show one day later"
                        title="One day later"
                        @click="onChangeAnalyticsOffset((activeAnalytics?.window.offset ?? 0) - 1)"
                    >
                        <ChevronRight class="size-4" />
                    </Button>
                </div>
            </div>

            <div class="mt-2.5 rounded-2xl border border-border bg-card p-3">
                <div
                    v-if="analyticsState === 'loading' && !activeAnalytics"
                    class="h-40 animate-pulse rounded-xl bg-muted"
                    aria-label="Loading history"
                />
                <div
                    v-else-if="analyticsState === 'error' && !activeAnalytics"
                    class="text-xs text-destructive"
                >
                    {{ analyticsError }}
                </div>
                <div v-else>
                    <div
                        v-if="!activeAnalytics || graphDays.length === 0"
                        class="py-6 text-center text-xs text-muted-foreground"
                    >
                        No history for these 8 days.
                    </div>
                    <div v-else>
                        <div
                            class="tabular flex justify-between pr-1 pl-10 text-[10px] font-medium text-muted-foreground"
                        >
                            <span
                                v-for="day in graphDays"
                                :key="day.date"
                                class="flex-1 text-center"
                                :class="[
                                    isWeekend(day.date) ? 'text-rose-500 dark:text-rose-400' : '',
                                    day.isToday ? 'font-bold text-foreground' : '',
                                ]"
                                :title="isWeekend(day.date) ? 'Weekend' : undefined"
                            >
                                {{ formatDayLabel(day.date, day.isToday) }}
                            </span>
                        </div>
                        <div
                            ref="chartScrollEl"
                            class="themed-scroll mt-2 h-96 overflow-y-auto pr-1"
                            style="touch-action: pan-y"
                            @pointerdown="onTimelinePointerDown"
                            @pointermove="onTimelinePointerMove"
                            @pointerup="onTimelinePointerEnd"
                            @pointercancel="onTimelinePointerEnd"
                        >
                            <div ref="chartEl" class="relative" :style="chartStyle">
                                <div class="tabular absolute inset-y-0 left-0 w-9">
                                    <span
                                        v-for="label in timeLabels"
                                        :key="label.minutes"
                                        class="absolute -translate-y-1/2 text-[10px]"
                                        :class="
                                            label.minutes % 60 === 0
                                                ? 'font-medium text-muted-foreground'
                                                : 'text-muted-foreground/50'
                                        "
                                        :style="{
                                            top: `${((label.minutes - displayRange.min) / displayRange.span) * 100}%`,
                                        }"
                                    >
                                        {{ label.label }}
                                    </span>
                                </div>
                                <TooltipProvider :delay-duration="100">
                                    <div class="absolute inset-y-0 right-0 left-9">
                                        <div
                                            v-for="(day, idx) in graphDays"
                                            :key="`col-${idx}`"
                                            class="absolute inset-y-0"
                                            :class="
                                                day.isToday
                                                    ? 'bg-foreground/[0.035]'
                                                    : isWeekend(day.date)
                                                      ? 'bg-rose-500/[0.03]'
                                                      : ''
                                            "
                                            :style="{
                                                left: `${(idx / dayCount) * 100}%`,
                                                width: `${100 / dayCount}%`,
                                            }"
                                        />
                                        <div
                                            v-for="label in timeLabels"
                                            :key="`line-${label.minutes}`"
                                            class="absolute right-0 left-0 border-t"
                                            :class="
                                                label.minutes % 60 === 0
                                                    ? 'border-border'
                                                    : 'border-border/50'
                                            "
                                            :style="{
                                                top: `${((label.minutes - displayRange.min) / displayRange.span) * 100}%`,
                                            }"
                                        />
                                        <div
                                            v-for="tick in quarterTicks"
                                            :key="`tick-${tick}`"
                                            class="absolute right-0 left-0 border-t border-border/30"
                                            :style="{
                                                top: `${((tick - displayRange.min) / displayRange.span) * 100}%`,
                                            }"
                                        />
                                        <div
                                            v-if="nowLineStyle"
                                            class="absolute right-0 left-0 z-[1] h-0 border-t-[1.5px] border-rose-500"
                                            :style="nowLineStyle"
                                        >
                                            <span class="absolute -top-[4px] -left-[4px] size-[7px] rounded-full bg-rose-500" />
                                        </div>
                                        <Tooltip v-for="point in graphPoints" :key="point.key">
                                            <TooltipTrigger as-child>
                                                <button
                                                    type="button"
                                                    class="absolute z-[2] flex size-7 -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full outline-none focus-visible:ring-2 focus-visible:ring-ring"
                                                    :style="{
                                                        left: pointStyle(point).left,
                                                        top: pointStyle(point).top,
                                                    }"
                                                    :aria-label="formatPointLabel({ timestamp: point.timestamp, predicted: point.predicted })"
                                                    @click.stop="selectedTimelinePoint = point"
                                                    @focus="selectedTimelinePoint = point"
                                                >
                                                    <span
                                                        class="size-2.5 rounded-full border-[1.5px] ring-2 ring-card"
                                                        :class="point.predicted ? 'opacity-60' : ''"
                                                        :style="{
                                                            backgroundColor: point.predicted ? 'transparent' : point.color,
                                                            borderColor: point.color,
                                                        }"
                                                    />
                                                </button>
                                            </TooltipTrigger>
                                            <TooltipContent side="top" class="text-[11px]">
                                                {{ getRouteShortName(point.routeId) }} ·
                                                {{ formatPointLabel({ timestamp: point.timestamp, predicted: point.predicted }) }}
                                            </TooltipContent>
                                        </Tooltip>
                                    </div>
                                </TooltipProvider>
                            </div>
                        </div>
                        <div
                            v-if="selectedTimelinePoint"
                            class="mt-2 flex items-center gap-2 rounded-xl bg-muted px-3 py-2 text-xs text-foreground"
                            role="status"
                        >
                            <span
                                class="size-2.5 shrink-0 rounded-full border-[1.5px]"
                                :class="selectedTimelinePoint.predicted ? 'opacity-60' : ''"
                                :style="{
                                    backgroundColor: selectedTimelinePoint.predicted ? 'transparent' : selectedTimelinePoint.color,
                                    borderColor: selectedTimelinePoint.color,
                                }"
                            />
                            <span class="tabular min-w-0 flex-1">
                                <span class="font-semibold">{{ getRouteShortName(selectedTimelinePoint.routeId) }}</span>
                                · {{ selectedTimelinePoint.dayLabel }}
                                · {{ formatPointLabel(selectedTimelinePoint) }}
                            </span>
                            <button
                                type="button"
                                class="grid size-5 place-items-center rounded-full text-muted-foreground hover:text-foreground"
                                aria-label="Close selected timeline event"
                                @click="selectedTimelinePoint = null"
                            >
                                ×
                            </button>
                        </div>
                    </div>
                    <div class="mt-3 flex items-center gap-4 text-[11px] text-muted-foreground">
                        <span class="flex items-center gap-1.5">
                            <span class="size-2 rounded-full bg-foreground/70" />
                            Actual
                        </span>
                        <span class="flex items-center gap-1.5">
                            <span class="size-2 rounded-full border-[1.5px] border-foreground/70 opacity-60" />
                            Predicted today
                        </span>
                        <span class="flex items-center gap-1.5">
                            <span class="h-0 w-3 border-t-[1.5px] border-rose-500" />
                            Now
                        </span>
                    </div>
                </div>
            </div>
        </section>
    </div>
</template>
