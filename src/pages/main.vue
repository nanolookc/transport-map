<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { Switch } from "@/components/ui/switch";
import { Button } from "@/components/ui/button";
import {
    Star,
    X,
    Sun,
    Moon,
    Search,
    RotateCcw,
    LocateFixed,
    LoaderCircle,
    Plus,
    Minus,
    Settings2,
    BusFront,
    TramFront,
    Route as RouteIcon,
    Gauge,
    Clock,
    Accessibility,
    Bike,
} from "lucide-vue-next";
import { readableTextOn } from "@/lib/utils";
import { Input } from "@/components/ui/input";
import {
    Dialog,
    DialogContent,
    DialogHeader,
    DialogTitle,
} from "@/components/ui/dialog";
import {
    Drawer,
    DrawerClose,
    DrawerContent,
    DrawerHeader,
    DrawerTitle,
} from "@/components/ui/drawer";
import StopPanel from "@/components/stop.vue";
import RouteList from "@/components/RouteList.vue";
import DirectionFilter from "@/components/DirectionFilter.vue";

declare global {
    interface Window {
        L: any;
    }
}

type Vehicle = {
    id: number;
    label: string;
    latitude: number | null;
    longitude: number | null;
    timestamp: string;
    speed: number;
    route_id: number;
    trip_id: string | null;
    vehicle_type: number;
    bike_accessible: string;
    wheelchair_accessible: string;
};

type Route = {
    agency_id: number;
    route_id: number;
    route_short_name: string;
    route_long_name: string;
    route_color: string;
    route_type: number;
    route_desc: string;
};

type Trip = {
    route_id: number;
    trip_id: string;
    trip_headsign: string;
    direction_id: number;
    block_id: number;
    shape_id: string;
};

type ShapePoint = {
    shape_id: string;
    shape_pt_lat: number;
    shape_pt_lon: number;
    shape_pt_sequence: number;
};

type Stop = {
    stop_id: number;
    stop_name: string;
    stop_lat: number;
    stop_lon: number;
    location_type: number;
    stop_code: string;
};

type StopTime = {
    trip_id: string;
    stop_id: number;
    stop_sequence: number;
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
    stop: Stop;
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

type LeafletMap = {
    setView: (coords: [number, number], zoom: number) => void;
    flyTo: (coords: [number, number], zoom: number) => void;
    fitBounds: (
        bounds: unknown,
        options?: { padding?: [number, number] },
    ) => void;
    createPane: (name: string) => { style: { zIndex: string } };
    zoomIn: () => void;
    zoomOut: () => void;
    getZoom: () => number;
    on: (event: string, handler: () => void) => void;
    remove: () => void;
    removeLayer: (layer: unknown) => void;
};

type LeafletMarker = {
    addTo: (map: LeafletMap) => void;
    setLatLng: (coords: [number, number]) => void;
    setIcon: (icon: unknown) => void;
    setZIndexOffset: (offset: number) => void;
    on: (event: string, handler: () => void) => void;
};

type LeafletLayer = any;
type LeafletCircleMarker = any;

type LatLng = {
    lat: number;
    lon: number;
};

const mapEl = ref<HTMLDivElement | null>(null);
const selectedVehicle = ref<Vehicle | null>(null);
const selectedRouteIds = ref<number[]>([]);
const directionFilter = ref<"all" | "0" | "1">("all");
const selectedStop = ref<Stop | null>(null);
const showAllVehicles = ref(true);
const showAllRoutes = ref(true);
const favoriteRouteIds = ref<number[]>([]);
const showStaleVehicles = ref(false);
const debugOpen = ref(false);
const showUnknownRoutes = ref(false);
const mobileRoutesOpen = ref(false);
const mobileStopOpen = ref(false);
const mobileStopSnapPoint = ref<number | string>(0.7);
const desktopStopOpen = ref(false);
const isMobile = ref(false);
const mapZoom = ref(12);
const nowTick = ref(Date.now());
const routeSearch = ref("");
const isDark = ref(false);
const isTouchUi = ref(false);
const loadState = ref<"idle" | "loading" | "error">("idle");
const errorMessage = ref<string | null>(null);
const locationState = ref<"idle" | "loading" | "success" | "error">("idle");
const locationMessage = ref<string | null>(null);
const lastFetch = ref<Date | null>(null);
const routes = ref<Route[]>([]);
const routesLoadState = ref<"idle" | "loading" | "error">("idle");
const routesError = ref<string | null>(null);
const latestVehicles = ref<Vehicle[]>([]);
const trips = ref<Trip[]>([]);
const tripsLoadState = ref<"idle" | "loading" | "error">("idle");
const tripsError = ref<string | null>(null);
const shapesLoadState = ref<"idle" | "loading" | "error">("idle");
const shapesError = ref<string | null>(null);
const stopsLoadState = ref<"idle" | "loading" | "error">("idle");
const stopsError = ref<string | null>(null);
const stopTimesLoadState = ref<"idle" | "loading" | "error">("idle");
const stopTimesError = ref<string | null>(null);
const shapesById = ref<Map<string, ShapePoint[]>>(new Map());
const stopsById = ref<Map<number, Stop>>(new Map());
const stopTimesByStopId = ref<Map<number, Set<string>>>(new Map());
const stopAnalyticsCache = ref<Map<string, StopAnalytics>>(new Map());
const stopAnalyticsOffset = ref(0);
const stopAnalyticsState = ref<"idle" | "loading" | "error">("idle");
const stopAnalyticsError = ref<string | null>(null);
const liveStopArrivalsCache = ref<Map<number, LiveStopArrivals>>(new Map());
const liveStopArrivalsState = ref<"idle" | "loading" | "error">("idle");
const liveStopArrivalsError = ref<string | null>(null);
const selectedStopId = computed(() => selectedStop.value?.stop_id);
const savedRouteView = ref<{
    showAllRoutes: boolean;
    showAllVehicles: boolean;
    showUnknownRoutes: boolean;
    selectedRouteIds: number[];
} | null>(null);

let map: LeafletMap | null = null;
let refreshTimer: number | null = null;
let liveStopTimer: number | null = null;
let tickTimer: number | null = null;
let locationMessageTimer: number | null = null;
let didFitBounds = false;
const markersById = new Map<number, LeafletMarker>();
const vehiclesById = new Map<number, Vehicle>();
const lastPositionsById = new Map<number, LatLng>();
const lastBearingsById = new Map<number, number>();
const markerPositionsById = new Map<number, LatLng>();
const markerAnimationFramesById = new Map<number, number>();
const stopMarkersById = new Map<number, LeafletCircleMarker>();
const routeLayers: LeafletLayer[] = [];
const stopLayers: LeafletLayer[] = [];
let lastSelectedStopId: number | null = null;
let userLocationMarker: LeafletLayer | null = null;
let userLocationAccuracy: LeafletLayer | null = null;

const apiUrl = "/api/proxy/vehicles";
const routesUrl = "/api/proxy/routes";
const tripsUrl = "/api/proxy/trips";
const shapesUrl = "/api/proxy/shapes";
const stopsUrl = "/api/proxy/stops";
const stopTimesUrl = "/api/proxy/stop_times";

// CARTO basemaps now require an API key, so we use the standard OSM tiles and
// tone them down (light) or invert them (dark) with a CSS filter on the layer.
const BASEMAP_TILES = "https://tile.openstreetmap.org/{z}/{x}/{y}.png";
const TILE_ATTRIBUTION =
    '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors';
const VEHICLE_REFRESH_MS = 15_000;
const VEHICLE_MOTION_MS = 650;

const normalizeHexColor = (value: string): string | null => {
    if (!value) return null;
    const raw = value.trim().replace(/^#/, "");
    if (/^[0-9a-fA-F]{3}$/.test(raw)) {
        const expanded = raw
            .split("")
            .map((ch) => `${ch}${ch}`)
            .join("");
        return `#${expanded.toLowerCase()}`;
    }
    if (/^[0-9a-fA-F]{6}$/.test(raw)) {
        return `#${raw.toLowerCase()}`;
    }
    return null;
};

const hexToHsl = (hex: string): [number, number, number] => {
    const clean = hex.replace("#", "");
    const r = parseInt(clean.slice(0, 2), 16) / 255;
    const g = parseInt(clean.slice(2, 4), 16) / 255;
    const b = parseInt(clean.slice(4, 6), 16) / 255;
    const max = Math.max(r, g, b);
    const min = Math.min(r, g, b);
    const l = (max + min) / 2;
    if (max === min) return [0, 0, l];
    const d = max - min;
    const s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
    let h = 0;
    if (max === r) h = ((g - b) / d + (g < b ? 6 : 0)) / 6;
    else if (max === g) h = ((b - r) / d + 2) / 6;
    else h = ((r - g) / d + 4) / 6;
    return [h, s, l];
};

const hslToHex = (h: number, s: number, l: number): string => {
    const hue2rgb = (p: number, q: number, t: number) => {
        let tt = t;
        if (tt < 0) tt += 1;
        if (tt > 1) tt -= 1;
        if (tt < 1 / 6) return p + (q - p) * 6 * tt;
        if (tt < 1 / 2) return q;
        if (tt < 2 / 3) return p + (q - p) * (2 / 3 - tt) * 6;
        return p;
    };
    let r: number, g: number, b: number;
    if (s === 0) {
        r = g = b = l;
    } else {
        const q = l < 0.5 ? l * (1 + s) : l + s - l * s;
        const p = 2 * l - q;
        r = hue2rgb(p, q, h + 1 / 3);
        g = hue2rgb(p, q, h);
        b = hue2rgb(p, q, h - 1 / 3);
    }
    const toHex = (v: number) =>
        Math.round(v * 255)
            .toString(16)
            .padStart(2, "0");
    return `#${toHex(r)}${toHex(g)}${toHex(b)}`;
};

const ensureVisibleColor = (hex: string): string => {
    if (!hex || hex.length < 3) return hex;
    const normalized = normalizeHexColor(hex);
    if (!normalized) return hex;
    const [h, s, l] = hexToHsl(normalized);
    if (isDark.value && s < 0.15 && l < 0.42) {
        // Colourless (black/dark grey) routes: invert to near-white on the dark map
        // instead of lifting them into a muddy grey.
        return "#eceef2";
    }
    if (isDark.value && l < 0.42) {
        // Lift dark colors just enough for dark map contrast, without washing into white.
        const newL = Math.max(l, 0.45 + l * 0.3);
        return hslToHex(h, s, newL);
    }
    if (!isDark.value && l > 0.85) {
        return hslToHex(h, Math.min(s * 1.2, 1), Math.min(l, 0.7));
    }
    return normalized;
};

const applyThemeClass = () => {
    document.documentElement.classList.toggle("dark", isDark.value);
    document
        .querySelector('meta[name="theme-color"]')
        ?.setAttribute("content", isDark.value ? "#1b1c21" : "#ffffff");
};

const toggleTheme = () => {
    isDark.value = !isDark.value;
    applyThemeClass();
    try {
        localStorage.setItem("local-bus:theme", isDark.value ? "dark" : "light");
    } catch {}
    applyVehicleFilter();
    refreshRouteLayersIfReady();
    if (stopsById.value.size > 0) addAllStops();
};

const checkMobile = () => {
    isMobile.value = window.innerWidth < 768;
};

const showLocationMessage = (message: string) => {
    locationMessage.value = message;
    if (locationMessageTimer) {
        window.clearTimeout(locationMessageTimer);
    }
    locationMessageTimer = window.setTimeout(() => {
        locationMessage.value = null;
        locationMessageTimer = null;
    }, 4000);
};

const focusUserLocation = () => {
    if (!map || locationState.value === "loading") return;
    if (!("geolocation" in navigator)) {
        locationState.value = "error";
        showLocationMessage("Location is not supported by this browser");
        return;
    }

    locationState.value = "loading";
    locationMessage.value = null;
    navigator.geolocation.getCurrentPosition(
        (position) => {
            if (!map) return;
            const L = window.L;
            const coords: [number, number] = [
                position.coords.latitude,
                position.coords.longitude,
            ];

            if (userLocationMarker) map.removeLayer(userLocationMarker);
            if (userLocationAccuracy) map.removeLayer(userLocationAccuracy);

            userLocationAccuracy = L.circle(coords, {
                radius: position.coords.accuracy,
                color: "#2563eb",
                weight: 1,
                opacity: 0.35,
                fillColor: "#3b82f6",
                fillOpacity: 0.08,
                pane: "userLocation",
            }).addTo(map);
            userLocationMarker = L.circleMarker(coords, {
                radius: 7,
                color: "#ffffff",
                weight: 3,
                fillColor: "#2563eb",
                fillOpacity: 1,
                pane: "userLocation",
            }).addTo(map);

            map.flyTo(coords, 16);
            locationState.value = "success";
        },
        (error) => {
            locationState.value = "error";
            const message =
                error.code === error.PERMISSION_DENIED
                    ? "Allow location access to find yourself on the map"
                    : "Could not determine your location";
            showLocationMessage(message);
        },
        {
            enableHighAccuracy: true,
            timeout: 10000,
            maximumAge: 30000,
        },
    );
};

const loadLeaflet = () =>
    new Promise<void>((resolve, reject) => {
        if (window.L) {
            resolve();
            return;
        }

        const script = document.createElement("script");
        script.src = "https://unpkg.com/leaflet@1.9.4/dist/leaflet.js";
        script.crossOrigin = "";
        script.async = true;
        script.onload = () => resolve();
        script.onerror = () => reject(new Error("Failed to load Leaflet"));
        document.head.appendChild(script);
    });

const getVehicleAgeMinutes = (vehicle: Vehicle) => {
    const timestamp = new Date(vehicle.timestamp).getTime();
    if (Number.isNaN(timestamp)) {
        return Number.POSITIVE_INFINITY;
    }
    return (Date.now() - timestamp) / 60000;
};

const isVehicleStale = (vehicle: Vehicle) => getVehicleAgeMinutes(vehicle) > 60;

const getVehicleFreshness = (vehicle: Vehicle) => {
    const ageMinutes = getVehicleAgeMinutes(vehicle);
    if (ageMinutes <= 2) return "live";
    if (ageMinutes <= 15) return "aging";
    return "stale";
};

const escapeHtml = (value: string) =>
    value.replace(/[&<>"']/g, (ch) => `&#${ch.charCodeAt(0)};`);

const toRad = (deg: number) => (deg * Math.PI) / 180;
const toDeg = (rad: number) => (rad * 180) / Math.PI;

const computeBearing = (
    fromLat: number,
    fromLon: number,
    toLat: number,
    toLon: number,
) => {
    const phi1 = toRad(fromLat);
    const phi2 = toRad(toLat);
    const delta = toRad(toLon - fromLon);
    const y = Math.sin(delta) * Math.cos(phi2);
    const x =
        Math.cos(phi1) * Math.sin(phi2) -
        Math.sin(phi1) * Math.cos(phi2) * Math.cos(delta);
    const bearing = Math.atan2(y, x);
    return (toDeg(bearing) + 360) % 360;
};

const computeBearingFromShape = (
    lat: number,
    lon: number,
    points: ShapePoint[],
) => {
    if (points.length < 2) return null;
    const lat0 = toRad(lat);
    const cosLat0 = Math.cos(lat0);
    const point = {
        x: toRad(lon) * cosLat0,
        y: toRad(lat),
    };

    let bestStart: ShapePoint | null = null;
    let bestEnd: ShapePoint | null = null;
    let bestDistance = Number.POSITIVE_INFINITY;

    for (let i = 0; i < points.length - 1; i += 1) {
        const start = points[i]!;
        const end = points[i + 1]!;
        const startX = toRad(start.shape_pt_lon) * cosLat0;
        const startY = toRad(start.shape_pt_lat);
        const endX = toRad(end.shape_pt_lon) * cosLat0;
        const endY = toRad(end.shape_pt_lat);
        const dx = endX - startX;
        const dy = endY - startY;
        let t = 0;
        if (dx !== 0 || dy !== 0) {
            t =
                ((point.x - startX) * dx + (point.y - startY) * dy) /
                (dx * dx + dy * dy);
            if (t < 0) t = 0;
            if (t > 1) t = 1;
        }
        const projX = startX + t * dx;
        const projY = startY + t * dy;
        const distX = point.x - projX;
        const distY = point.y - projY;
        const distance = distX * distX + distY * distY;
        if (distance < bestDistance) {
            bestDistance = distance;
            bestStart = start;
            bestEnd = end;
        }
    }

    if (!bestStart || !bestEnd) return null;
    return computeBearing(
        bestStart.shape_pt_lat,
        bestStart.shape_pt_lon,
        bestEnd.shape_pt_lat,
        bestEnd.shape_pt_lon,
    );
};

const getVehicleRouteBearing = (vehicle: Vehicle) => {
    if (!hasValidVehiclePosition(vehicle)) return null;
    if (!vehicle.trip_id) return null;
    const trip = tripById.value.get(vehicle.trip_id);
    if (!trip) return null;
    const points = shapesById.value.get(trip.shape_id);
    if (!points) return null;
    return computeBearingFromShape(vehicle.latitude, vehicle.longitude, points);
};

const createVehicleIcon = (
    vehicle: Vehicle,
    bearing: number | null,
    isSelected: boolean,
) => {
    const L = window.L;
    const known = knownRouteIdsSet.value.has(vehicle.route_id);
    const bg = known
        ? getRouteColor(vehicle.route_id)
        : isDark.value
          ? "#6b7280"
          : "#4b5563";
    const fg = readableTextOn(bg);
    const label = escapeHtml(
        known ? getRouteShortName(vehicle.route_id) : String(vehicle.route_id ?? "?"),
    );
    const classes = ["vm", `is-${getVehicleFreshness(vehicle)}`];
    if (bearing === null) classes.push("is-unknown");
    if (isSelected) classes.push("is-selected");
    return L.divIcon({
        className: "vehicle-icon",
        html: `<div class="${classes.join(" ")}" style="--vm-bg:${bg};--vm-fg:${fg};--vm-rot:${bearing ?? 0}deg"><span class="vm-heading"></span><span class="vm-pill">${label}</span></div>`,
        iconSize: [36, 36],
        iconAnchor: [18, 18],
    });
};

const clearRouteLayers = () => {
    if (!map) return;
    routeLayers.splice(0).forEach((layer) => map?.removeLayer(layer));
};

const addPolyline = (points: ShapePoint[], color: string, focused: boolean) => {
    if (!map || points.length === 0) return;
    const L = window.L;
    const latLngs = points.map((point) => [
        point.shape_pt_lat,
        point.shape_pt_lon,
    ]);
    const casing = L.polyline(latLngs, {
        color: isDark.value ? "#111215" : "#ffffff",
        weight: focused ? 9 : 5.5,
        opacity: focused ? 0.95 : 0.8,
        lineCap: "round",
        lineJoin: "round",
        interactive: false,
        pane: "routeCasing",
    });
    const line = L.polyline(latLngs, {
        color,
        weight: focused ? 5 : 2.5,
        opacity: focused ? 1 : 0.75,
        lineCap: "round",
        lineJoin: "round",
        interactive: false,
        pane: "routes",
    });
    casing.addTo(map);
    line.addTo(map);
    routeLayers.push(casing, line);
};

const clearStopLayers = () => {
    if (!map) return;
    stopLayers.splice(0).forEach((layer) => map?.removeLayer(layer));
    stopMarkersById.clear();
};

const isStopDimmed = (stopId: number) => {
    const shouldDim = !showAllRoutes.value && selectedRouteIds.value.length > 0;
    const canCheckStops = stopTimesByStopId.value.size > 0;
    if (!shouldDim || !canCheckStops) return false;
    const selectedSet = new Set(selectedRouteIds.value);
    const stopRouteIds = getStopRouteIds(stopId);
    return !stopRouteIds.some((routeId) => selectedSet.has(routeId));
};

const getStopMarkerStyle = (stopId: number, isSelected: boolean) => {
    const dimStop = isStopDimmed(stopId);
    const dark = isDark.value;
    const zoom = mapZoom.value;
    // Scale with zoom so the city overview isn't buried under stop dots, while
    // keeping close-up targets comfortably tappable on touch screens.
    const touchBoost = isTouchUi.value ? 1.5 : 0;
    const baseRadius =
        zoom >= 17 ? 7 : zoom >= 16 ? 6 : zoom >= 15 ? 5 : zoom >= 14 ? 4 : zoom >= 13 ? 3 : 2;
    const radius = isSelected ? Math.max(9, baseRadius + 3) : baseRadius + (zoom >= 15 ? touchBoost : 0);
    const ink = dark ? "#e5e7eb" : "#1f2430";
    const paper = dark ? "#26282e" : "#ffffff";
    return {
        radius,
        color: isSelected ? paper : ink,
        weight: isSelected ? 3 : zoom >= 14 ? 1.5 : 1,
        fillColor: isSelected ? ink : paper,
        opacity: dimStop ? 0.25 : isSelected ? 1 : zoom >= 14 ? 0.85 : 0.6,
        fillOpacity: dimStop ? 0.35 : 1,
        pane: "stops",
    };
};

const addAllStops = () => {
    if (!map || stopsById.value.size === 0) return;
    clearStopLayers();
    const L = window.L;
    const selectedStopId = selectedStop.value?.stop_id ?? null;
    stopsById.value.forEach((stop) => {
        const isSelected = selectedStopId === stop.stop_id;
        const marker = L.circleMarker(
            [stop.stop_lat, stop.stop_lon],
            getStopMarkerStyle(stop.stop_id, isSelected),
        );
        marker.bindTooltip(stop.stop_name, { direction: "top" });
        marker.on("click", () => {
            selectedStop.value = stop;
            selectedVehicle.value = null;
            fetchStopAnalytics(stop.stop_id);
            fetchLiveStopArrivals(stop.stop_id);
        });
        marker.addTo(map);
        stopLayers.push(marker);
        stopMarkersById.set(stop.stop_id, marker);
    });
    lastSelectedStopId = selectedStopId;
};

const updateSelectedStopHighlight = () => {
    const nextId = selectedStop.value?.stop_id ?? null;
    if (nextId === lastSelectedStopId) return;
    if (lastSelectedStopId !== null) {
        const previousMarker = stopMarkersById.get(lastSelectedStopId);
        if (previousMarker) {
            previousMarker.setStyle(
                getStopMarkerStyle(lastSelectedStopId, false),
            );
        }
    }
    if (nextId !== null) {
        const nextMarker = stopMarkersById.get(nextId);
        if (nextMarker) {
            nextMarker.setStyle(getStopMarkerStyle(nextId, true));
        }
    }
    lastSelectedStopId = nextId;
};

const updateStopStyles = () => {
    if (!map || stopMarkersById.size === 0) return;
    const selectedStopId = selectedStop.value?.stop_id ?? null;
    stopMarkersById.forEach((marker, stopId) => {
        marker.setStyle(getStopMarkerStyle(stopId, selectedStopId === stopId));
    });
};

const routeById = computed(() => {
    const map = new Map<number, Route>();
    routes.value.forEach((route) => map.set(route.route_id, route));
    return map;
});

const tripById = computed(() => {
    const map = new Map<string, Trip>();
    trips.value.forEach((trip) => map.set(trip.trip_id, trip));
    return map;
});

const selectedRoutesSet = computed(() => new Set(selectedRouteIds.value));
const favoriteRoutesSet = computed(() => new Set(favoriteRouteIds.value));
const knownRouteIdsSet = computed(() => {
    const set = new Set<number>();
    routes.value.forEach((route) => set.add(route.route_id));
    return set;
});
const onlineVehiclesCount = computed(
    () =>
        latestVehicles.value.filter(
            (vehicle) => getVehicleAgeMinutes(vehicle) <= 2,
        ).length,
);
const onlineRoutesCount = computed(() => {
    const set = new Set<number>();
    latestVehicles.value.forEach((vehicle) => {
        if (
            getVehicleAgeMinutes(vehicle) <= 2 &&
            knownRouteIdsSet.value.has(vehicle.route_id)
        ) {
            set.add(vehicle.route_id);
        }
    });
    return set.size;
});

const onKeyDown = (event: KeyboardEvent) => {
    if (event.key !== "Escape") return;
    if (debugOpen.value || mobileRoutesOpen.value || mobileStopOpen.value) return;
    if (selectedVehicle.value || selectedStop.value) {
        desktopStopOpen.value = false;
        clearSelection();
    }
};

const zoomIn = () => map?.zoomIn();
const zoomOut = () => map?.zoomOut();

const liveStatus = computed<"live" | "idle" | "error">(() => {
    if (loadState.value === "error") return "error";
    if (!lastFetch.value) return "idle";
    return nowTick.value - lastFetch.value.getTime() > 3 * 60_000 ? "idle" : "live";
});

const lastFetchLabel = computed(() =>
    lastFetch.value
        ? lastFetch.value.toLocaleTimeString([], {
              hour: "2-digit",
              minute: "2-digit",
              hour12: false,
          })
        : "—",
);

const routeSelectionLabel = computed(() =>
    showAllRoutes.value || selectedRouteIds.value.length === 0
        ? null
        : `${selectedRouteIds.value.length} selected`,
);

const selectedVehicleTrip = computed(() => {
    const tripId = selectedVehicle.value?.trip_id;
    return tripId ? (tripById.value.get(tripId) ?? null) : null;
});

const selectedVehicleRoute = computed(() => {
    const routeId = selectedVehicle.value?.route_id;
    return routeId != null ? (routeById.value.get(routeId) ?? null) : null;
});

const routeBadgeStyle = (routeId: number) => {
    const bg = knownRouteIdsSet.value.has(routeId)
        ? getRouteColor(routeId)
        : "#6b7280";
    return { backgroundColor: bg, color: readableTextOn(bg) };
};

const isAccessible = (value: string | null | undefined) => {
    if (typeof value !== "string") return false;
    const v = value.trim();
    return /^(1|yes|true)$/i.test(v) || /(^|_)accessible$/i.test(v);
};

const routeIdsToShow = computed(() => {
    if (showAllRoutes.value) {
        return routes.value.map((route) => route.route_id);
    }
    if (selectedRouteIds.value.length === 0) {
        return routes.value.map((route) => route.route_id);
    }
    return selectedRouteIds.value;
});

const filteredRoutes = computed(() => {
    const query = routeSearch.value.trim().toLowerCase();
    if (!query) return routes.value;
    return routes.value.filter((route) => {
        const shortName = route.route_short_name?.toLowerCase() ?? "";
        const longName = route.route_long_name?.toLowerCase() ?? "";
        const idValue = String(route.route_id);
        return (
            shortName.includes(query) ||
            longName.includes(query) ||
            idValue.includes(query)
        );
    });
});

const unknownRouteIds = computed(() => {
    const ids = new Set<number>();
    latestVehicles.value.forEach((vehicle) => {
        if (
            typeof vehicle.route_id === "number" &&
            !knownRouteIdsSet.value.has(vehicle.route_id)
        ) {
            ids.add(vehicle.route_id);
        }
    });
    return Array.from(ids).sort((a, b) => a - b);
});

const shouldShowUnknownRoutes = computed(() => {
    if (showUnknownRoutes.value) return true;
    return selectedRouteIds.value.some(
        (routeId) => !knownRouteIdsSet.value.has(routeId),
    );
});

const getRouteShortName = (routeId: number) => {
    const route = routeById.value.get(routeId);
    if (!route) return `#${routeId}`;
    return route.route_short_name || route.route_long_name || `#${routeId}`;
};

const getStopRouteLabels = (stopId: number) => {
    const tripIds = stopTimesByStopId.value.get(stopId);
    if (!tripIds) return [];
    const routeIds = new Set<number>();
    tripIds.forEach((tripId) => {
        const trip = tripById.value.get(tripId);
        if (trip) routeIds.add(trip.route_id);
    });
    const labels = Array.from(routeIds).map((routeId) =>
        getRouteShortName(routeId),
    );
    labels.sort((a, b) => a.localeCompare(b, "en", { numeric: true }));
    return labels;
};

const getStopRouteIds = (stopId: number) => {
    const tripIds = stopTimesByStopId.value.get(stopId);
    if (!tripIds) return [];
    const routeIds = new Set<number>();
    tripIds.forEach((tripId) => {
        const trip = tripById.value.get(tripId);
        if (trip) routeIds.add(trip.route_id);
    });
    return Array.from(routeIds).sort((a, b) => a - b);
};

const getVehicleDirectionId = (tripId: string | null) => {
    if (!tripId) return null;
    const trip = tripById.value.get(tripId);
    return trip ? trip.direction_id : null;
};

const getRouteDescription = (routeId: number) => {
    const route = routeById.value.get(routeId);
    if (!route) return "N/A";
    return route.route_desc || route.route_long_name || "N/A";
};

const getStopLocationTypeLabel = (locationType: number) => {
    if (locationType === 0) return "Stop";
    if (locationType === 1) return "Station";
    return `Type ${locationType}`;
};

const getStopTripCount = (stopId: number) => {
    const tripIds = stopTimesByStopId.value.get(stopId);
    return tripIds ? tripIds.size : 0;
};

const formatRelativeTime = (timestamp: string) => {
    const parsed = new Date(timestamp);
    const diffMs = nowTick.value - parsed.getTime();
    if (Number.isNaN(diffMs)) return "Unknown";
    const diffSeconds = Math.floor(diffMs / 1000);
    if (diffSeconds < 60) {
        return `${diffSeconds} sec ago`;
    }
    const diffMinutes = Math.floor(diffSeconds / 60);
    if (diffMinutes < 60) return `${diffMinutes} min ago`;
    const diffHours = Math.floor(diffMinutes / 60);
    if (diffHours < 24) return `${diffHours} h ago`;
    const diffDays = Math.floor(diffHours / 24);
    return `${diffDays} d ago`;
};

const isRouteSelected = (routeId: number) =>
    selectedRoutesSet.value.has(routeId);

const isUnknownRouteId = (routeId: number) =>
    !knownRouteIdsSet.value.has(routeId);

const isRouteFavorite = (routeId: number) =>
    favoriteRoutesSet.value.has(routeId);

const toggleRouteSelection = (
    routeId: number,
    checked: boolean | "indeterminate",
) => {
    if (checked === true && showAllRoutes.value) {
        showAllRoutes.value = false;
        showAllVehicles.value = false;
        selectedRouteIds.value = [routeId];
        if (isUnknownRouteId(routeId)) {
            showUnknownRoutes.value = true;
        }
        return;
    }
    if (checked === true && isUnknownRouteId(routeId)) {
        showUnknownRoutes.value = true;
    }
    const selected = new Set(selectedRouteIds.value);
    if (checked === false || checked === "indeterminate") {
        selected.delete(routeId);
    } else {
        selected.add(routeId);
    }
    selectedRouteIds.value = Array.from(selected);
};

const stopAnalyticsCacheKey = (stopId: number, offset: number) =>
    `${stopId}:${offset}`;

const fetchStopAnalytics = async (stopId: number, offset = 0) => {
    const cacheKey = stopAnalyticsCacheKey(stopId, offset);
    if (stopAnalyticsCache.value.has(cacheKey)) {
        stopAnalyticsState.value = "idle";
        return;
    }
    stopAnalyticsState.value = "loading";
    stopAnalyticsError.value = null;
    try {
        const response = await fetch(
            `/api/analytics/stop/${stopId}?offset=${offset}`,
        );
        if (!response.ok) {
            throw new Error(`Analytics error: ${response.status}`);
        }
        const data = (await response.json()) as StopAnalytics;
        stopAnalyticsCache.value.set(cacheKey, data);
        stopAnalyticsState.value = "idle";
    } catch (error) {
        stopAnalyticsState.value = "error";
        stopAnalyticsError.value =
            error instanceof Error ? error.message : "Failed to load analytics";
    }
};

const changeStopAnalyticsOffset = (offset: number) => {
    const stopId = selectedStop.value?.stop_id;
    if (stopId == null) return;
    const nextOffset = Math.min(22, Math.max(0, Math.floor(offset)));
    stopAnalyticsOffset.value = nextOffset;
    fetchStopAnalytics(stopId, nextOffset);
};

const fetchLiveStopArrivals = async (stopId: number) => {
    liveStopArrivalsState.value = liveStopArrivalsCache.value.has(stopId)
        ? "idle"
        : "loading";
    liveStopArrivalsError.value = null;
    try {
        const response = await fetch(`/api/live/stop/${stopId}`);
        if (!response.ok) {
            throw new Error(`Live ETA error: ${response.status}`);
        }
        const data = (await response.json()) as LiveStopArrivals;
        liveStopArrivalsCache.value.set(stopId, data);
        liveStopArrivalsState.value = "idle";
    } catch (error) {
        liveStopArrivalsState.value = "error";
        liveStopArrivalsError.value =
            error instanceof Error ? error.message : "Failed to load live ETA";
    }
};

const toggleFavoriteRoute = (routeId: number) => {
    const favorites = new Set(favoriteRouteIds.value);
    if (favorites.has(routeId)) {
        favorites.delete(routeId);
    } else {
        favorites.add(routeId);
    }
    favoriteRouteIds.value = Array.from(favorites);
};

const openRouteFromFavorite = (routeId: number) => {
    if (showAllRoutes.value) {
        showAllRoutes.value = false;
        showAllVehicles.value = false;
        selectedRouteIds.value = [routeId];
        if (isUnknownRouteId(routeId)) {
            showUnknownRoutes.value = true;
        }
        return;
    }
    const selected = new Set(selectedRouteIds.value);
    if (selected.has(routeId)) {
        selected.delete(routeId);
    } else {
        selected.add(routeId);
    }
    selectedRouteIds.value = Array.from(selected);
};

const applyAllFavorites = () => {
    const favorites = new Set(favoriteRouteIds.value);
    if (favorites.size === 0) return;
    if (showAllRoutes.value) {
        showAllRoutes.value = false;
        showAllVehicles.value = false;
        selectedRouteIds.value = Array.from(favorites);
        return;
    }
    const allFavoritesActive = favoriteRouteIds.value.every((routeId) =>
        selectedRoutesSet.value.has(routeId),
    );
    showAllRoutes.value = false;
    showAllVehicles.value = false;
    if (allFavoritesActive) {
        showAllRoutes.value = true;
        showAllVehicles.value = true;
        selectedRouteIds.value = [];
        return;
    }
    const selected = new Set(selectedRouteIds.value);
    favoriteRouteIds.value.forEach((routeId) => selected.add(routeId));
    selectedRouteIds.value = Array.from(selected);
};

const resetRouteSelection = () => {
    showAllRoutes.value = false;
    selectedRouteIds.value = [];
};

const setShowAllVehicles = (checked: boolean) => {
    showAllVehicles.value = checked;
};

const setShowAllRoutes = (checked: boolean) => {
    showAllRoutes.value = checked;
};

const applyStopRoutes = (stopId: number) => {
    const stopRouteIds = getStopRouteIds(stopId);
    showAllRoutes.value = false;
    showAllVehicles.value = false;
    selectedRouteIds.value = stopRouteIds;
};

const toggleStopRoute = (routeId: number, stopId: number) => {
    if (showAllRoutes.value) {
        showAllRoutes.value = false;
        showAllVehicles.value = false;
        selectedRouteIds.value = [routeId];
        if (isUnknownRouteId(routeId)) {
            showUnknownRoutes.value = true;
        }
        return;
    }
    if (isUnknownRouteId(routeId)) {
        showUnknownRoutes.value = true;
    }
    const selected = new Set(selectedRouteIds.value);
    if (selected.has(routeId)) {
        selected.delete(routeId);
    } else {
        selected.add(routeId);
    }
    selectedRouteIds.value = Array.from(selected);
    if (selectedRouteIds.value.length === 0) {
        selectedRouteIds.value = getStopRouteIds(stopId);
    }
};

const isStopAllActive = (stopId: number) => {
    if (showAllRoutes.value) return true;
    const stopRouteIds = getStopRouteIds(stopId);
    if (stopRouteIds.length === 0) return false;
    return stopRouteIds.every((routeId) =>
        selectedRoutesSet.value.has(routeId),
    );
};

const getStopAnalytics = (stopId: number) =>
    stopAnalyticsCache.value.get(
        stopAnalyticsCacheKey(stopId, stopAnalyticsOffset.value),
    ) ?? null;

const getLiveStopArrivals = (stopId: number) =>
    liveStopArrivalsCache.value.get(stopId) ?? null;

const downloadDataset = async (name: string, url: string) => {
    try {
        const response = await fetch(url);
        if (!response.ok) {
            throw new Error(`Download error: ${response.status}`);
        }
        const data = await response.json();
        const blob = new Blob([JSON.stringify(data, null, 2)], {
            type: "application/json",
        });
        const link = document.createElement("a");
        link.href = URL.createObjectURL(blob);
        link.download = `${name}.txt`;
        document.body.appendChild(link);
        link.click();
        link.remove();
        URL.revokeObjectURL(link.href);
    } catch (error) {
        console.error("Download failed", error);
    }
};

const getRouteColor = (routeId: number) => {
    const route = routeById.value.get(routeId);
    const raw = route?.route_color || (isDark.value ? "#a0a0b0" : "#0f172a");
    return ensureVisibleColor(raw);
};

const rememberRouteView = () => {
    if (savedRouteView.value) return;
    savedRouteView.value = {
        showAllRoutes: showAllRoutes.value,
        showAllVehicles: showAllVehicles.value,
        showUnknownRoutes: showUnknownRoutes.value,
        selectedRouteIds: [...selectedRouteIds.value],
    };
};

const restoreRouteView = () => {
    if (!savedRouteView.value) return;
    showAllRoutes.value = savedRouteView.value.showAllRoutes;
    showAllVehicles.value = savedRouteView.value.showAllVehicles;
    showUnknownRoutes.value = savedRouteView.value.showUnknownRoutes;
    selectedRouteIds.value = [...savedRouteView.value.selectedRouteIds];
    savedRouteView.value = null;
};

const clearSelection = () => {
    selectedVehicle.value = null;
    selectedStop.value = null;
    restoreRouteView();
};

const hasValidVehiclePosition = (
    vehicle: Vehicle,
): vehicle is Vehicle & { latitude: number; longitude: number } => {
    if (
        !Number.isFinite(vehicle.latitude) ||
        !Number.isFinite(vehicle.longitude)
    ) {
        return false;
    }

    if (
        vehicle.latitude! < -90 ||
        vehicle.latitude! > 90 ||
        vehicle.longitude! < -180 ||
        vehicle.longitude! > 180
    ) {
        return false;
    }

    return !(vehicle.latitude === 0 && vehicle.longitude === 0);
};

const moveMarkerSmoothly = (
    id: number,
    marker: LeafletMarker,
    target: LatLng,
) => {
    const previousFrame = markerAnimationFramesById.get(id);
    if (previousFrame !== undefined) {
        window.cancelAnimationFrame(previousFrame);
    }
    const start = markerPositionsById.get(id) ?? target;
    if (start.lat === target.lat && start.lon === target.lon) {
        marker.setLatLng([target.lat, target.lon]);
        markerPositionsById.set(id, target);
        markerAnimationFramesById.delete(id);
        return;
    }
    const startedAt = performance.now();
    const step = (now: number) => {
        const progress = Math.min((now - startedAt) / VEHICLE_MOTION_MS, 1);
        const position = {
            lat: start.lat + (target.lat - start.lat) * progress,
            lon: start.lon + (target.lon - start.lon) * progress,
        };
        marker.setLatLng([position.lat, position.lon]);
        markerPositionsById.set(id, position);
        if (progress < 1) {
            markerAnimationFramesById.set(id, window.requestAnimationFrame(step));
        } else {
            markerAnimationFramesById.delete(id);
        }
    };
    markerAnimationFramesById.set(id, window.requestAnimationFrame(step));
};

const updateMarkers = (vehicles: Vehicle[]) => {
    if (!map) return;
    const L = window.L;
    const seen = new Set<number>();

    vehicles.forEach((vehicle) => {
        if (!hasValidVehiclePosition(vehicle)) {
            return;
        }
        seen.add(vehicle.id);
        vehiclesById.set(vehicle.id, vehicle);

        const routeBearing = getVehicleRouteBearing(vehicle);
        const previous = lastPositionsById.get(vehicle.id);
        let bearing: number | null = null;
        if (
            previous &&
            (previous.lat !== vehicle.latitude ||
                previous.lon !== vehicle.longitude)
        ) {
            bearing = computeBearing(
                previous.lat,
                previous.lon,
                vehicle.latitude,
                vehicle.longitude,
            );
            lastBearingsById.set(vehicle.id, bearing);
        } else if (previous) {
            bearing = lastBearingsById.get(vehicle.id) ?? null;
        }
        if (!previous) {
            lastPositionsById.set(vehicle.id, {
                lat: vehicle.latitude,
                lon: vehicle.longitude,
            });
        } else if (
            previous.lat !== vehicle.latitude ||
            previous.lon !== vehicle.longitude
        ) {
            lastPositionsById.set(vehicle.id, {
                lat: vehicle.latitude,
                lon: vehicle.longitude,
            });
        }

        let marker = markersById.get(vehicle.id);
        const isSelected = selectedVehicle.value?.id === vehicle.id;
        const icon = createVehicleIcon(
            vehicle,
            routeBearing ?? bearing,
            isSelected,
        );
        if (!marker) {
            const newMarker = L.marker([vehicle.latitude, vehicle.longitude], {
                icon,
                zIndexOffset: isSelected ? 1000 : 0,
                keyboard: false,
            });
            newMarker.on("click", () => {
                selectedVehicle.value = vehiclesById.get(vehicle.id) ?? null;
                selectedStop.value = null;
                if (vehicle.route_id) {
                    rememberRouteView();
                    showAllVehicles.value = false;
                    showAllRoutes.value = false;
                    selectedRouteIds.value = [vehicle.route_id];
                    if (isUnknownRouteId(vehicle.route_id)) {
                        showUnknownRoutes.value = true;
                    }
                }
            });
            newMarker.addTo(map);
            markersById.set(vehicle.id, newMarker);
            markerPositionsById.set(vehicle.id, {
                lat: vehicle.latitude,
                lon: vehicle.longitude,
            });
        } else {
            moveMarkerSmoothly(vehicle.id, marker, {
                lat: vehicle.latitude,
                lon: vehicle.longitude,
            });
            marker.setIcon(icon);
            marker.setZIndexOffset(isSelected ? 1000 : 0);
        }
    });

    markersById.forEach((marker, id) => {
        if (!seen.has(id)) {
            map?.removeLayer(marker);
            markersById.delete(id);
            vehiclesById.delete(id);
            lastPositionsById.delete(id);
            lastBearingsById.delete(id);
            markerPositionsById.delete(id);
            const animationFrame = markerAnimationFramesById.get(id);
            if (animationFrame !== undefined) window.cancelAnimationFrame(animationFrame);
            markerAnimationFramesById.delete(id);
        }
    });

    if (!didFitBounds && vehicles.length > 0) {
        const boundsVehicles = vehicles.filter(hasValidVehiclePosition);
        if (boundsVehicles.length === 0) return;
        const bounds = L.latLngBounds(
            boundsVehicles.map((vehicle) => [
                vehicle.latitude,
                vehicle.longitude,
            ]),
        );
        map.fitBounds(bounds, { padding: [32, 32] });
        didFitBounds = true;
    }
};

const buildShapesIndex = (data: ShapePoint[]) => {
    const grouped = new Map<string, ShapePoint[]>();
    data.forEach((point) => {
        if (!grouped.has(point.shape_id)) {
            grouped.set(point.shape_id, []);
        }
        grouped.get(point.shape_id)?.push(point);
    });
    grouped.forEach((points) => {
        points.sort((a, b) => a.shape_pt_sequence - b.shape_pt_sequence);
    });
    shapesById.value = grouped;
};

const buildStopsIndex = (data: Stop[]) => {
    const map = new Map<number, Stop>();
    data.forEach((stop) => map.set(stop.stop_id, stop));
    stopsById.value = map;
};

const buildStopTimesIndex = (data: StopTime[]) => {
    const byStop = new Map<number, Set<string>>();
    data.forEach((stopTime) => {
        if (!byStop.has(stopTime.stop_id)) {
            byStop.set(stopTime.stop_id, new Set());
        }
        byStop.get(stopTime.stop_id)?.add(stopTime.trip_id);
    });
    stopTimesByStopId.value = byStop;
};

const applyVehicleFilter = () => {
    const allowUnknown = showUnknownRoutes.value;
    const isAllowedRoute = (routeId: number) =>
        allowUnknown || knownRouteIdsSet.value.has(routeId);
    const direction =
        directionFilter.value === "all" ? null : Number(directionFilter.value);
    if (showAllVehicles.value) {
        const filtered = showStaleVehicles.value
            ? latestVehicles.value.filter(
                  (vehicle) =>
                      isAllowedRoute(vehicle.route_id) &&
                      (direction === null ||
                          getVehicleDirectionId(vehicle.trip_id) === direction),
              )
            : latestVehicles.value.filter(
                  (vehicle) =>
                      !isVehicleStale(vehicle) &&
                      isAllowedRoute(vehicle.route_id) &&
                      (direction === null ||
                          getVehicleDirectionId(vehicle.trip_id) === direction),
              );
        updateMarkers(filtered);
        return;
    }
    const selected = selectedRoutesSet.value;
    const filtered =
        selected.size === 0
            ? latestVehicles.value.filter(
                  (vehicle) =>
                      knownRouteIdsSet.value.has(vehicle.route_id) &&
                      (showStaleVehicles.value || !isVehicleStale(vehicle)) &&
                      isAllowedRoute(vehicle.route_id) &&
                      (direction === null ||
                          getVehicleDirectionId(vehicle.trip_id) === direction),
              )
            : latestVehicles.value.filter(
                  (vehicle) =>
                      selected.has(vehicle.route_id) &&
                      (showStaleVehicles.value || !isVehicleStale(vehicle)) &&
                      isAllowedRoute(vehicle.route_id) &&
                      (direction === null ||
                          getVehicleDirectionId(vehicle.trip_id) === direction),
              );
    updateMarkers(filtered);
    if (
        selectedVehicle.value &&
        ((selected.size > 0 && !selected.has(selectedVehicle.value.route_id)) ||
            (selected.size === 0 &&
                !knownRouteIdsSet.value.has(selectedVehicle.value.route_id)))
    ) {
        selectedVehicle.value = null;
    }
};

const applyRouteLayers = () => {
    clearRouteLayers();
    const direction =
        directionFilter.value === "all" ? null : Number(directionFilter.value);
    const routeIds = routeIdsToShow.value;
    if (routeIds.length === 0) return;
    const focused = !showAllRoutes.value && selectedRouteIds.value.length > 0;

    routeIds.forEach((routeId) => {
        const color = getRouteColor(routeId);
        const tripsForRoute = trips.value.filter(
            (trip) =>
                trip.route_id === routeId &&
                (direction === null || trip.direction_id === direction),
        );
        if (tripsForRoute.length === 0) return;

        const tripsByDirection = new Map<number, Trip>();
        tripsForRoute.forEach((trip) => {
            if (!tripsByDirection.has(trip.direction_id)) {
                tripsByDirection.set(trip.direction_id, trip);
            }
        });

        tripsByDirection.forEach((trip) => {
            const points = shapesById.value.get(trip.shape_id);
            if (points) {
                addPolyline(points, color, focused);
            }
            // Stops are shown globally now.
        });
    });
};

const refreshRouteLayersIfReady = () => {
    if (routeIdsToShow.value.length === 0) return;
    if (shapesById.value.size === 0) return;
    applyRouteLayers();
};

const fetchVehicles = async () => {
    loadState.value = "loading";
    errorMessage.value = null;
    try {
        const response = await fetch(apiUrl);
        if (!response.ok) {
            throw new Error(`API error: ${response.status}`);
        }
        const payload = await response.json();
        const vehicles = Array.isArray(payload)
            ? (payload as Vehicle[])
            : ((payload?.vehicles ?? []) as Vehicle[]);
        latestVehicles.value = vehicles;
        applyVehicleFilter();
        if (selectedVehicle.value) {
            const updated = vehicles.find(
                (vehicle) => vehicle.id === selectedVehicle.value?.id,
            );
            selectedVehicle.value = updated ?? null;
        }
        lastFetch.value = payload?.fetchedAt
            ? new Date(payload.fetchedAt)
            : new Date();
        loadState.value = "idle";
    } catch (error) {
        loadState.value = "error";
        errorMessage.value =
            error instanceof Error ? error.message : "Failed to load vehicles";
    }
};

const fetchTrips = async () => {
    tripsLoadState.value = "loading";
    tripsError.value = null;
    try {
        const response = await fetch(tripsUrl);
        if (!response.ok) {
            throw new Error(`Trips API error: ${response.status}`);
        }
        trips.value = (await response.json()) as Trip[];
        tripsLoadState.value = "idle";
        refreshRouteLayersIfReady();
    } catch (error) {
        tripsLoadState.value = "error";
        tripsError.value =
            error instanceof Error ? error.message : "Failed to load trips";
    }
};

const fetchShapes = async () => {
    if (shapesById.value.size > 0) return;
    shapesLoadState.value = "loading";
    shapesError.value = null;
    try {
        const response = await fetch(shapesUrl);
        if (!response.ok) {
            throw new Error(`Shapes API error: ${response.status}`);
        }
        const data = (await response.json()) as ShapePoint[];
        buildShapesIndex(data);
        shapesLoadState.value = "idle";
        refreshRouteLayersIfReady();
    } catch (error) {
        shapesLoadState.value = "error";
        shapesError.value =
            error instanceof Error ? error.message : "Failed to load shapes";
    }
};

const fetchStops = async () => {
    stopsLoadState.value = "loading";
    stopsError.value = null;
    try {
        const response = await fetch(stopsUrl);
        if (!response.ok) {
            throw new Error(`Stops API error: ${response.status}`);
        }
        const data = (await response.json()) as Stop[];
        buildStopsIndex(data);
        stopsLoadState.value = "idle";
        addAllStops();
        refreshRouteLayersIfReady();
    } catch (error) {
        stopsLoadState.value = "error";
        stopsError.value =
            error instanceof Error ? error.message : "Failed to load stops";
    }
};

const fetchStopTimes = async () => {
    stopTimesLoadState.value = "loading";
    stopTimesError.value = null;
    try {
        const response = await fetch(stopTimesUrl);
        if (!response.ok) {
            throw new Error(`Stop times API error: ${response.status}`);
        }
        const data = (await response.json()) as StopTime[];
        buildStopTimesIndex(data);
        stopTimesLoadState.value = "idle";
        updateStopStyles();
        refreshRouteLayersIfReady();
    } catch (error) {
        stopTimesLoadState.value = "error";
        stopTimesError.value =
            error instanceof Error
                ? error.message
                : "Failed to load stop times";
    }
};

const fetchRoutes = async () => {
    routesLoadState.value = "loading";
    routesError.value = null;
    try {
        const response = await fetch(routesUrl);
        if (!response.ok) {
            throw new Error(`Routes API error: ${response.status}`);
        }
        const data = (await response.json()) as Route[];
        routes.value = data.sort((a, b) =>
            a.route_short_name.localeCompare(b.route_short_name, "en", {
                numeric: true,
            }),
        );
        routesLoadState.value = "idle";
        applyVehicleFilter();
        if (showAllRoutes.value) {
            fetchShapes().then(refreshRouteLayersIfReady);
        }
    } catch (error) {
        routesLoadState.value = "error";
        routesError.value =
            error instanceof Error ? error.message : "Failed to load routes";
    }
};

const initMap = async () => {
    if (!mapEl.value) return;
    await loadLeaflet();
    const L = window.L;

    const mapInstance = L.map(mapEl.value, {
        zoomControl: false,
    });
    mapInstance.createPane("routeCasing").style.zIndex = "399";
    mapInstance.createPane("routes").style.zIndex = "400";
    mapInstance.createPane("stops").style.zIndex = "550";
    mapInstance.createPane("userLocation").style.zIndex = "650";
    map = mapInstance;

    const tileLayer = L.tileLayer(BASEMAP_TILES, {
        maxZoom: 19,
        attribution: TILE_ATTRIBUTION,
        className: "basemap-tiles",
    });
    tileLayer.addTo(mapInstance);

    mapInstance.setView([47.16, 27.58], 12);
    mapZoom.value = mapInstance.getZoom();
    mapInstance.on("zoomend", () => {
        const next = mapInstance.getZoom();
        if (next === mapZoom.value) return;
        mapZoom.value = next;
        updateStopStyles();
    });

    fetchRoutes();
    fetchTrips();
    fetchStops();
    fetchStopTimes();
    await fetchVehicles();
    refreshTimer = window.setInterval(fetchVehicles, VEHICLE_REFRESH_MS);
    liveStopTimer = window.setInterval(() => {
        const stopId = selectedStop.value?.stop_id;
        if (stopId == null) return;
        fetchLiveStopArrivals(stopId);
    }, VEHICLE_REFRESH_MS);
};

onMounted(() => {
    checkMobile();
    window.addEventListener("resize", checkMobile);
    isTouchUi.value =
        window.matchMedia("(hover: none), (pointer: coarse)").matches ||
        navigator.maxTouchPoints > 0;
    let storedTheme: string | null = null;
    try {
        storedTheme = localStorage.getItem("local-bus:theme");
    } catch {}
    isDark.value =
        storedTheme === "dark" ||
        (storedTheme === null &&
            window.matchMedia("(prefers-color-scheme: dark)").matches);
    applyThemeClass();
    document.addEventListener("keydown", onKeyDown);
    initMap();
    tickTimer = window.setInterval(() => {
        nowTick.value = Date.now();
    }, 10_000);
    try {
        const stored = localStorage.getItem("local-bus:favorites");
        if (stored) {
            const parsed = JSON.parse(stored);
            if (Array.isArray(parsed)) {
                favoriteRouteIds.value = parsed
                    .map((value) => Number(value))
                    .filter((value) => !Number.isNaN(value));
            }
        }
    } catch (error) {
        console.warn("Failed to load favorites", error);
    }
});

watch(
    selectedRouteIds,
    () => {
        applyVehicleFilter();
        updateStopStyles();
        if (routeIdsToShow.value.length > 0) {
            fetchShapes().then(refreshRouteLayersIfReady);
        } else {
            clearRouteLayers();
        }
    },
    { deep: true },
);

watch(directionFilter, () => {
    refreshRouteLayersIfReady();
    applyVehicleFilter();
});

watch(
    stopsById,
    () => {
        addAllStops();
    },
    { deep: true },
);

watch(selectedStop, () => {
    updateSelectedStopHighlight();
    if (selectedStop.value) {
        stopAnalyticsOffset.value = 0;
        fetchStopAnalytics(selectedStop.value.stop_id, 0);
        fetchLiveStopArrivals(selectedStop.value.stop_id);
    }
    if (selectedStop.value && isMobile.value) {
        mobileStopSnapPoint.value = 0.7;
        mobileStopOpen.value = true;
    } else if (selectedStop.value && !isMobile.value) {
        desktopStopOpen.value = true;
    }
});

watch(mobileStopOpen, (open) => {
    if (open) mobileStopSnapPoint.value = 0.7;
});

watch(selectedVehicle, () => {
    applyVehicleFilter();
    if (selectedVehicle.value && isMobile.value) {
        selectedStop.value = null;
        mobileStopOpen.value = false;
    } else if (selectedVehicle.value && !isMobile.value) {
        selectedStop.value = null;
        desktopStopOpen.value = false;
    }
});

watch(mobileStopOpen, (value) => {
    if (!value) {
        selectedStop.value = null;
    }
});

watch(desktopStopOpen, (value) => {
    if (!value) {
        selectedStop.value = null;
    }
});

watch(isMobile, (value) => {
    if (selectedStop.value) {
        if (value) {
            mobileStopOpen.value = true;
            desktopStopOpen.value = false;
        } else {
            mobileStopOpen.value = false;
            desktopStopOpen.value = true;
        }
    }
});

watch(showAllVehicles, () => {
    applyVehicleFilter();
});

watch(selectedVehicle, () => {
    applyVehicleFilter();
});

watch(showStaleVehicles, () => {
    applyVehicleFilter();
});

watch(showUnknownRoutes, () => {
    applyVehicleFilter();
});

watch([selectedVehicle, selectedStop], ([vehicle, stop]) => {
    if (!vehicle && !stop) {
        savedRouteView.value = null;
    }
});

watch(showAllRoutes, () => {
    updateStopStyles();
    if (routeIdsToShow.value.length > 0) {
        fetchShapes().then(refreshRouteLayersIfReady);
    } else {
        clearRouteLayers();
    }
});

watch(
    favoriteRouteIds,
    (next) => {
        try {
            localStorage.setItem("local-bus:favorites", JSON.stringify(next));
        } catch (error) {
            console.warn("Failed to save favorites", error);
        }
    },
    { deep: true },
);

onBeforeUnmount(() => {
    window.removeEventListener("resize", checkMobile);
    document.removeEventListener("keydown", onKeyDown);
    if (refreshTimer) {
        window.clearInterval(refreshTimer);
    }
    if (liveStopTimer) {
        window.clearInterval(liveStopTimer);
    }
    if (tickTimer) {
        window.clearInterval(tickTimer);
    }
    markerAnimationFramesById.forEach((frame) => window.cancelAnimationFrame(frame));
    markerAnimationFramesById.clear();
    if (locationMessageTimer) {
        window.clearTimeout(locationMessageTimer);
    }
    map?.remove();
});
</script>


<template>
    <section class="relative h-dvh w-full overflow-hidden bg-background md:flex">
        <!-- ───────────── Desktop sidebar ───────────── -->
        <aside
            class="relative z-10 hidden h-full w-[340px] shrink-0 flex-col border-r border-sidebar-border bg-sidebar md:flex xl:w-[380px]"
        >
            <header class="flex items-center gap-3 px-5 pt-5 pb-4">
                <div
                    class="grid size-10 shrink-0 place-items-center rounded-xl bg-primary text-primary-foreground shadow-sm"
                >
                    <BusFront class="size-5" />
                </div>
                <div class="min-w-0 flex-1">
                    <div class="text-[15px] font-semibold tracking-tight">
                        Transport
                    </div>
                    <div
                        class="tabular mt-0.5 flex items-center gap-1.5 text-xs text-muted-foreground"
                        :title="errorMessage ?? `Updated ${lastFetchLabel}`"
                    >
                        <span
                            class="live-dot"
                            :class="{
                                'is-error': liveStatus === 'error',
                                'is-idle': liveStatus === 'idle',
                            }"
                        />
                        <span v-if="liveStatus === 'error'" class="text-destructive">
                            Connection lost
                        </span>
                        <span v-else class="truncate">
                            {{ onlineVehiclesCount }} live · {{ onlineRoutesCount }} routes ·
                            {{ lastFetchLabel }}
                        </span>
                    </div>
                </div>
                <button
                    type="button"
                    class="grid size-9 place-items-center rounded-lg text-muted-foreground transition hover:bg-accent hover:text-foreground"
                    :aria-label="isDark ? 'Switch to light theme' : 'Switch to dark theme'"
                    :title="isDark ? 'Light theme' : 'Dark theme'"
                    @click="toggleTheme"
                >
                    <Moon v-if="!isDark" class="size-[18px]" />
                    <Sun v-else class="size-[18px]" />
                </button>
                <button
                    type="button"
                    class="-mr-2 grid size-9 place-items-center rounded-lg text-muted-foreground transition hover:bg-accent hover:text-foreground"
                    aria-label="Map settings"
                    title="Map settings"
                    @click="debugOpen = true"
                >
                    <Settings2 class="size-[18px]" />
                </button>
            </header>

            <div class="space-y-3 px-5 pb-4">
                <div class="relative">
                    <Search
                        class="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground/70"
                    />
                    <Input
                        v-model="routeSearch"
                        placeholder="Search route or destination"
                        class="h-10 rounded-xl border-transparent bg-muted pl-9 text-sm shadow-none focus-visible:border-ring focus-visible:bg-background"
                    />
                </div>
                <DirectionFilter
                    :direction-filter="directionFilter"
                    @change="directionFilter = $event"
                />
            </div>

            <div
                class="flex items-center justify-between border-t border-sidebar-border px-5 pt-4 pb-2"
            >
                <div class="flex items-baseline gap-2">
                    <span
                        class="text-[11px] font-semibold tracking-wider text-muted-foreground uppercase"
                    >
                        Routes
                    </span>
                    <span v-if="routeSelectionLabel" class="text-xs text-muted-foreground/70">
                        {{ routeSelectionLabel }}
                    </span>
                </div>
                <button
                    v-if="selectedRouteIds.length > 0"
                    type="button"
                    class="-mr-1.5 flex items-center gap-1 rounded-md px-1.5 py-1 text-xs font-medium text-muted-foreground transition hover:bg-accent hover:text-foreground"
                    @click="resetRouteSelection"
                >
                    <RotateCcw class="size-3.5" />
                    Reset
                </button>
            </div>

            <div class="themed-scroll min-h-0 flex-1 overflow-y-auto px-3 pb-4">
                <RouteList
                    :routes="routes"
                    :filtered-routes="filteredRoutes"
                    :unknown-route-ids="unknownRouteIds"
                    :is-touch-ui="isTouchUi"
                    :is-route-selected="isRouteSelected"
                    :is-route-favorite="isRouteFavorite"
                    :toggle-route-selection="toggleRouteSelection"
                    :toggle-favorite-route="toggleFavoriteRoute"
                    :should-show-unknown-routes="shouldShowUnknownRoutes"
                    :get-route-color="getRouteColor"
                    :loading="routesLoadState === 'loading'"
                />
            </div>

            <div
                v-if="
                    shapesLoadState === 'loading' ||
                    tripsLoadState === 'loading' ||
                    stopsLoadState === 'loading' ||
                    stopTimesLoadState === 'loading' ||
                    routesError ||
                    shapesError ||
                    tripsError ||
                    stopsError ||
                    stopTimesError
                "
                class="flex items-center gap-2 border-t border-sidebar-border px-5 py-2.5 text-xs"
            >
                <template
                    v-if="
                        routesError ||
                        shapesError ||
                        tripsError ||
                        stopsError ||
                        stopTimesError
                    "
                >
                    <span class="text-destructive">
                        {{
                            routesError ||
                            shapesError ||
                            tripsError ||
                            stopsError ||
                            stopTimesError
                        }}
                    </span>
                </template>
                <template v-else>
                    <LoaderCircle class="size-3.5 animate-spin text-muted-foreground" />
                    <span class="text-muted-foreground">Loading map layers…</span>
                </template>
            </div>
        </aside>

        <!-- ───────────── Map area ───────────── -->
        <div class="absolute inset-0 md:relative md:min-w-0 md:flex-1">
            <div ref="mapEl" class="absolute inset-0 z-0"></div>

            <!-- Top overlay -->
            <div
                class="pointer-events-none absolute inset-x-0 top-0 z-1000 flex flex-col gap-2 p-3 pt-[max(0.75rem,env(safe-area-inset-top))] md:p-4"
            >
                <!-- Mobile toolbar -->
                <div
                    class="glass glow-accent-sm pointer-events-auto flex items-center gap-1.5 rounded-2xl p-1.5 md:hidden"
                >
                    <button
                        type="button"
                        class="flex h-10 shrink-0 items-center gap-2 rounded-xl bg-primary px-3.5 text-sm font-semibold text-primary-foreground transition active:scale-[0.97]"
                        aria-label="Open routes"
                        @click="mobileRoutesOpen = true"
                    >
                        <RouteIcon class="size-4" />
                        Routes
                        <span
                            v-if="!showAllRoutes && selectedRouteIds.length > 0"
                            class="tabular -mr-1 grid h-5 min-w-5 place-items-center rounded-full bg-primary-foreground/20 px-1.5 text-[11px]"
                        >
                            {{ selectedRouteIds.length }}
                        </span>
                    </button>
                    <div
                        class="tabular flex min-w-0 flex-1 items-center gap-2 px-2 text-xs"
                        role="status"
                    >
                        <span
                            class="live-dot"
                            :class="{
                                'is-error': liveStatus === 'error',
                                'is-idle': liveStatus === 'idle',
                            }"
                        />
                        <span v-if="liveStatus === 'error'" class="truncate text-destructive">
                            Connection lost
                        </span>
                        <span v-else class="min-w-0 truncate">
                            <span class="font-semibold text-foreground">{{ onlineVehiclesCount }}</span>
                            <span class="text-muted-foreground"> live · {{ lastFetchLabel }}</span>
                        </span>
                    </div>
                    <button
                        type="button"
                        class="grid size-10 shrink-0 place-items-center rounded-xl text-muted-foreground transition hover:text-foreground active:bg-accent"
                        :aria-label="isDark ? 'Switch to light theme' : 'Switch to dark theme'"
                        @click="toggleTheme"
                    >
                        <Moon v-if="!isDark" class="size-[18px]" />
                        <Sun v-else class="size-[18px]" />
                    </button>
                    <button
                        type="button"
                        class="grid size-10 shrink-0 place-items-center rounded-xl text-muted-foreground transition hover:text-foreground active:bg-accent"
                        aria-label="Map settings"
                        @click="debugOpen = true"
                    >
                        <Settings2 class="size-[18px]" />
                    </button>
                </div>

                <!-- Favourites -->
                <div
                    v-if="favoriteRouteIds.length > 0"
                    class="scrollbar-hide pointer-events-auto -mx-3 flex max-w-[100vw] gap-1.5 overflow-x-auto px-3 pb-1 md:mx-0 md:max-w-full md:self-start md:px-0"
                >
                    <button
                        type="button"
                        class="glass glow-accent-sm grid size-9 shrink-0 place-items-center rounded-full transition active:scale-95"
                        title="Toggle all favourites"
                        aria-label="Toggle all favourites"
                        @click="applyAllFavorites"
                    >
                        <Star class="size-4 fill-amber-400 text-amber-400" />
                    </button>
                    <button
                        v-for="routeId in favoriteRouteIds"
                        :key="routeId"
                        type="button"
                        class="glow-accent-sm flex h-9 min-w-9 shrink-0 items-center justify-center gap-1.5 rounded-full px-3 text-sm font-bold transition active:scale-95"
                        :class="isRouteSelected(routeId) && !showAllRoutes ? '' : 'glass text-foreground'"
                        :style="
                            isRouteSelected(routeId) && !showAllRoutes
                                ? routeBadgeStyle(routeId)
                                : undefined
                        "
                        :title="`Show route ${getRouteShortName(routeId)}`"
                        @click="openRouteFromFavorite(routeId)"
                    >
                        <span
                            v-if="!(isRouteSelected(routeId) && !showAllRoutes)"
                            class="size-2 rounded-full"
                            :style="{ backgroundColor: routeBadgeStyle(routeId).backgroundColor }"
                        />
                        {{ getRouteShortName(routeId) }}
                    </button>
                </div>
            </div>

            <!-- Location (mobile: top right, under toolbar) -->
            <div
                class="absolute right-3 z-1000 flex items-start gap-2 md:hidden"
                :class="favoriteRouteIds.length > 0 ? 'top-[124px]' : 'top-[80px]'"
            >
                <div
                    v-if="locationMessage"
                    role="status"
                    class="glass-strong glow-accent-sm max-w-56 rounded-xl px-3 py-2 text-xs text-foreground"
                >
                    {{ locationMessage }}
                </div>
                <button
                    type="button"
                    class="map-btn size-11 disabled:cursor-wait"
                    :class="
                        locationState === 'success'
                            ? '!text-blue-600 dark:!text-blue-400'
                            : locationState === 'error'
                              ? '!text-destructive'
                              : ''
                    "
                    :disabled="locationState === 'loading'"
                    aria-label="Show my location"
                    @click="focusUserLocation"
                >
                    <LoaderCircle v-if="locationState === 'loading'" class="size-[18px] animate-spin" />
                    <LocateFixed v-else class="size-[18px]" />
                </button>
            </div>

            <!-- Map controls (desktop) -->
            <div
                class="absolute bottom-8 z-1000 hidden flex-col items-end gap-2 transition-[right] duration-300 md:flex"
                :class="desktopStopOpen && selectedStop ? 'right-[432px] xl:right-[452px]' : 'right-4'"
            >
                <div class="flex items-center gap-2">
                    <div
                        v-if="locationMessage"
                        role="status"
                        class="glass-strong glow-accent-sm max-w-64 rounded-xl px-3 py-2 text-xs text-foreground"
                    >
                        {{ locationMessage }}
                    </div>
                    <button
                        type="button"
                        class="map-btn disabled:cursor-wait"
                        :class="
                            locationState === 'success'
                                ? '!text-blue-600 dark:!text-blue-400'
                                : locationState === 'error'
                                  ? '!text-destructive'
                                  : ''
                        "
                        :disabled="locationState === 'loading'"
                        aria-label="Show my location"
                        title="My location"
                        @click="focusUserLocation"
                    >
                        <LoaderCircle v-if="locationState === 'loading'" class="size-[18px] animate-spin" />
                        <LocateFixed v-else class="size-[18px]" />
                    </button>
                </div>
                <div class="glass glow-accent-sm flex flex-col overflow-hidden rounded-full">
                    <button
                        type="button"
                        class="grid size-10 place-items-center text-muted-foreground transition hover:bg-accent hover:text-foreground"
                        aria-label="Zoom in"
                        title="Zoom in"
                        @click="zoomIn"
                    >
                        <Plus class="size-[18px]" />
                    </button>
                    <div class="mx-2.5 h-px bg-border" />
                    <button
                        type="button"
                        class="grid size-10 place-items-center text-muted-foreground transition hover:bg-accent hover:text-foreground"
                        aria-label="Zoom out"
                        title="Zoom out"
                        @click="zoomOut"
                    >
                        <Minus class="size-[18px]" />
                    </button>
                </div>
            </div>

            <!-- Vehicle card -->
            <Transition
                enter-active-class="transition duration-200 ease-out"
                enter-from-class="translate-y-3 opacity-0 md:translate-y-0 md:translate-x-3"
                leave-active-class="transition duration-150 ease-in"
                leave-to-class="translate-y-3 opacity-0 md:translate-y-0 md:translate-x-3"
            >
                <div
                    v-if="selectedVehicle"
                    class="glass-strong glow-accent absolute inset-x-3 bottom-[max(0.75rem,env(safe-area-inset-bottom))] z-1000 rounded-2xl p-4 md:inset-x-auto md:top-4 md:right-4 md:bottom-auto md:w-[360px]"
                    role="dialog"
                    aria-label="Vehicle details"
                >
                    <div class="flex items-start gap-3">
                        <div
                            class="grid h-12 min-w-12 shrink-0 place-items-center rounded-xl px-2 text-lg font-bold tracking-tight shadow-sm"
                            :style="routeBadgeStyle(selectedVehicle.route_id)"
                        >
                            {{
                                isUnknownRouteId(selectedVehicle.route_id)
                                    ? "?"
                                    : getRouteShortName(selectedVehicle.route_id)
                            }}
                        </div>
                        <div class="min-w-0 flex-1 pt-0.5">
                            <div class="flex items-center gap-1.5 text-xs text-muted-foreground">
                                <TramFront v-if="selectedVehicle.vehicle_type === 0" class="size-3.5" />
                                <BusFront v-else class="size-3.5" />
                                {{ selectedVehicle.vehicle_type === 0 ? "Tram" : "Bus" }}
                                {{ selectedVehicle.label }}
                            </div>
                            <div class="mt-0.5 text-[15px] leading-snug font-semibold text-foreground">
                                <template v-if="selectedVehicleTrip?.trip_headsign">
                                    <span class="text-muted-foreground">to</span>
                                    {{ selectedVehicleTrip.trip_headsign }}
                                </template>
                                <template v-else-if="isUnknownRouteId(selectedVehicle.route_id)">
                                    Unknown route
                                </template>
                                <template v-else>
                                    {{ getRouteDescription(selectedVehicle.route_id) }}
                                </template>
                            </div>
                        </div>
                        <button
                            type="button"
                            class="-mt-1 -mr-1 grid size-8 shrink-0 place-items-center rounded-full text-muted-foreground transition hover:bg-accent hover:text-foreground"
                            aria-label="Close"
                            @click="clearSelection"
                        >
                            <X class="size-4" />
                        </button>
                    </div>

                    <div class="tabular mt-4 grid grid-cols-2 gap-2">
                        <div class="rounded-xl bg-muted/70 px-3 py-2.5">
                            <div class="flex items-center gap-1.5 text-[11px] text-muted-foreground">
                                <Gauge class="size-3.5" /> Speed
                            </div>
                            <div class="mt-0.5 text-sm font-semibold">
                                {{ selectedVehicle.speed ?? 0 }}
                                <span class="font-normal text-muted-foreground">km/h</span>
                            </div>
                        </div>
                        <div class="rounded-xl bg-muted/70 px-3 py-2.5">
                            <div class="flex items-center gap-1.5 text-[11px] text-muted-foreground">
                                <Clock class="size-3.5" /> Last signal
                            </div>
                            <div
                                class="mt-0.5 text-sm font-semibold"
                                :class="{
                                    'text-amber-600 dark:text-amber-400':
                                        getVehicleFreshness(selectedVehicle) === 'aging',
                                    'text-destructive':
                                        getVehicleFreshness(selectedVehicle) === 'stale',
                                }"
                            >
                                {{ formatRelativeTime(selectedVehicle.timestamp) }}
                            </div>
                        </div>
                    </div>

                    <div
                        v-if="selectedVehicleRoute?.route_long_name"
                        class="mt-3 text-xs leading-relaxed text-muted-foreground"
                    >
                        {{ selectedVehicleRoute.route_long_name }}
                    </div>

                    <div
                        v-if="
                            isAccessible(selectedVehicle.wheelchair_accessible) ||
                            isAccessible(selectedVehicle.bike_accessible)
                        "
                        class="mt-3 flex flex-wrap gap-1.5"
                    >
                        <span
                            v-if="isAccessible(selectedVehicle.wheelchair_accessible)"
                            class="inline-flex items-center gap-1 rounded-full bg-blue-500/10 px-2 py-1 text-[11px] font-medium text-blue-700 dark:text-blue-300"
                        >
                            <Accessibility class="size-3.5" /> Wheelchair
                        </span>
                        <span
                            v-if="isAccessible(selectedVehicle.bike_accessible)"
                            class="inline-flex items-center gap-1 rounded-full bg-emerald-500/10 px-2 py-1 text-[11px] font-medium text-emerald-700 dark:text-emerald-300"
                        >
                            <Bike class="size-3.5" /> Bikes allowed
                        </span>
                    </div>
                </div>
            </Transition>

            <!-- Desktop stop panel -->
            <Transition
                enter-active-class="transition duration-200 ease-out"
                enter-from-class="translate-x-4 opacity-0"
                leave-active-class="transition duration-150 ease-in"
                leave-to-class="translate-x-4 opacity-0"
            >
                <aside
                    v-if="!isMobile && desktopStopOpen && selectedStop"
                    class="glass-strong glow-accent absolute right-4 bottom-4 z-1000 flex max-h-[calc(100%-2rem)] w-[400px] flex-col overflow-hidden rounded-2xl xl:w-[420px]"
                    aria-label="Stop details"
                >
                    <button
                        type="button"
                        class="absolute top-3.5 right-3.5 z-10 grid size-8 place-items-center rounded-full text-muted-foreground transition hover:bg-accent hover:text-foreground"
                        aria-label="Close stop details"
                        @click="desktopStopOpen = false"
                    >
                        <X class="size-4" />
                    </button>
                    <div class="themed-scroll min-h-0 flex-1 overflow-y-auto p-5">
                        <StopPanel
                            :stop="selectedStop"
                            :stop-route-labels="getStopRouteLabels(selectedStop.stop_id)"
                            :stop-route-ids="getStopRouteIds(selectedStop.stop_id)"
                            :trip-count="getStopTripCount(selectedStop.stop_id)"
                            :is-stop-all-active="isStopAllActive(selectedStop.stop_id)"
                            :show-all-routes="showAllRoutes"
                            :is-route-selected="isRouteSelected"
                            :get-route-short-name="getRouteShortName"
                            :get-route-color="getRouteColor"
                            :get-stop-location-type-label="getStopLocationTypeLabel"
                            :on-apply-stop-routes="
                                selectedStopId != null
                                    ? () => applyStopRoutes(selectedStopId!)
                                    : () => {}
                            "
                            :on-toggle-stop-route="
                                selectedStopId != null
                                    ? (routeId: number) => toggleStopRoute(routeId, selectedStopId!)
                                    : () => {}
                            "
                            :analytics="getStopAnalytics(selectedStop.stop_id)"
                            :analytics-state="stopAnalyticsState"
                            :analytics-error="stopAnalyticsError"
                            :on-change-analytics-offset="changeStopAnalyticsOffset"
                            :live-arrivals="getLiveStopArrivals(selectedStop.stop_id)"
                            :live-arrivals-state="liveStopArrivalsState"
                            :live-arrivals-error="liveStopArrivalsError"
                            :ensure-visible-color="ensureVisibleColor"
                        />
                    </div>
                </aside>
            </Transition>

            <!-- Mobile: routes drawer -->
            <Drawer v-model:open="mobileRoutesOpen">
                <DrawerContent class="h-[85dvh] !max-h-[85dvh] rounded-t-3xl border-0 bg-background">
                    <DrawerHeader class="px-4 pt-3 pb-3 text-left">
                        <div class="flex items-center justify-between gap-3">
                            <div class="flex items-baseline gap-2">
                                <DrawerTitle class="text-lg font-semibold tracking-tight">
                                    Routes
                                </DrawerTitle>
                                <span v-if="routeSelectionLabel" class="text-sm text-muted-foreground">
                                    {{ routeSelectionLabel }}
                                </span>
                            </div>
                            <div class="flex items-center gap-1">
                                <button
                                    v-if="selectedRouteIds.length > 0"
                                    type="button"
                                    class="flex h-8 items-center gap-1 rounded-full px-3 text-xs font-medium text-muted-foreground transition active:bg-accent"
                                    @click="resetRouteSelection"
                                >
                                    <RotateCcw class="size-3.5" />
                                    Reset
                                </button>
                                <DrawerClose as-child>
                                    <button
                                        type="button"
                                        class="grid size-8 place-items-center rounded-full bg-muted text-muted-foreground"
                                        aria-label="Close"
                                    >
                                        <X class="size-4" />
                                    </button>
                                </DrawerClose>
                            </div>
                        </div>
                        <div class="relative mt-3">
                            <Search
                                class="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground/70"
                            />
                            <Input
                                v-model="routeSearch"
                                placeholder="Search route or destination"
                                class="h-11 rounded-xl border-transparent bg-muted pl-9 text-base shadow-none focus-visible:bg-background"
                            />
                        </div>
                        <DirectionFilter
                            class="mt-3"
                            :direction-filter="directionFilter"
                            @change="directionFilter = $event"
                        />
                    </DrawerHeader>
                    <div class="themed-scroll min-h-0 flex-1 overflow-y-auto px-2 pb-6">
                        <RouteList
                            id-prefix="mobile-"
                            :routes="routes"
                            :filtered-routes="filteredRoutes"
                            :unknown-route-ids="unknownRouteIds"
                            :is-touch-ui="isTouchUi"
                            :is-route-selected="isRouteSelected"
                            :is-route-favorite="isRouteFavorite"
                            :toggle-route-selection="toggleRouteSelection"
                            :toggle-favorite-route="toggleFavoriteRoute"
                            :should-show-unknown-routes="shouldShowUnknownRoutes"
                            :get-route-color="getRouteColor"
                            :loading="routesLoadState === 'loading'"
                        />
                    </div>
                </DrawerContent>
            </Drawer>

            <!-- Mobile: stop drawer -->
            <Drawer
                v-model:open="mobileStopOpen"
                v-model:active-snap-point="mobileStopSnapPoint"
                :snap-points="[0.7, 1]"
            >
                <DrawerContent
                    v-if="selectedStop"
                    class="!mt-0 !h-[100dvh] !max-h-[100dvh] border-0 bg-background"
                    :class="mobileStopSnapPoint === 1 ? '!rounded-none' : '!rounded-t-3xl'"
                >
                    <DrawerTitle class="sr-only">{{ selectedStop.stop_name }}</DrawerTitle>
                    <DrawerClose as-child>
                        <button
                            type="button"
                            class="absolute top-6 right-4 z-10 grid size-8 place-items-center rounded-full bg-muted text-muted-foreground"
                            aria-label="Close stop details"
                        >
                            <X class="size-4" />
                        </button>
                    </DrawerClose>
                    <div class="themed-scroll min-h-0 flex-1 overflow-y-auto px-4 pt-3 pb-8">
                        <StopPanel
                            :stop="selectedStop"
                            :stop-route-labels="getStopRouteLabels(selectedStop.stop_id)"
                            :stop-route-ids="getStopRouteIds(selectedStop.stop_id)"
                            :trip-count="getStopTripCount(selectedStop.stop_id)"
                            :is-stop-all-active="isStopAllActive(selectedStop.stop_id)"
                            :show-all-routes="showAllRoutes"
                            :is-route-selected="isRouteSelected"
                            :get-route-short-name="getRouteShortName"
                            :get-route-color="getRouteColor"
                            :get-stop-location-type-label="getStopLocationTypeLabel"
                            :on-apply-stop-routes="
                                selectedStopId != null
                                    ? () => applyStopRoutes(selectedStopId!)
                                    : () => {}
                            "
                            :on-toggle-stop-route="
                                selectedStopId != null
                                    ? (routeId: number) => toggleStopRoute(routeId, selectedStopId!)
                                    : () => {}
                            "
                            :analytics="getStopAnalytics(selectedStop.stop_id)"
                            :analytics-state="stopAnalyticsState"
                            :analytics-error="stopAnalyticsError"
                            :on-change-analytics-offset="changeStopAnalyticsOffset"
                            :live-arrivals="getLiveStopArrivals(selectedStop.stop_id)"
                            :live-arrivals-state="liveStopArrivalsState"
                            :live-arrivals-error="liveStopArrivalsError"
                            :ensure-visible-color="ensureVisibleColor"
                        />
                    </div>
                </DrawerContent>
            </Drawer>
        </div>

        <!-- Settings -->
        <Dialog v-model:open="debugOpen">
            <DialogContent class="max-w-sm gap-0 rounded-2xl p-0 sm:max-w-sm">
                <DialogHeader class="px-5 pt-5 pb-3">
                    <DialogTitle class="text-base">Map settings</DialogTitle>
                </DialogHeader>
                <div class="divide-y divide-border px-5">
                    <label class="flex cursor-pointer items-center justify-between gap-4 py-3 text-sm">
                        <span>
                            All vehicles
                            <span class="block text-xs text-muted-foreground">Ignore route selection for vehicles</span>
                        </span>
                        <Switch :model-value="showAllVehicles" @update:model-value="setShowAllVehicles" />
                    </label>
                    <label class="flex cursor-pointer items-center justify-between gap-4 py-3 text-sm">
                        <span>
                            All route lines
                            <span class="block text-xs text-muted-foreground">Draw every route on the map</span>
                        </span>
                        <Switch :model-value="showAllRoutes" @update:model-value="setShowAllRoutes" />
                    </label>
                    <label class="flex cursor-pointer items-center justify-between gap-4 py-3 text-sm">
                        <span>
                            Stale vehicles
                            <span class="block text-xs text-muted-foreground">No signal for 60+ minutes</span>
                        </span>
                        <Switch
                            :model-value="showStaleVehicles"
                            @update:model-value="(val: boolean) => (showStaleVehicles = val)"
                        />
                    </label>
                    <label class="flex cursor-pointer items-center justify-between gap-4 py-3 text-sm">
                        <span>
                            Unknown routes
                            <span class="block text-xs text-muted-foreground">Vehicles with no matching route</span>
                        </span>
                        <Switch
                            :model-value="showUnknownRoutes"
                            @update:model-value="(val: boolean) => (showUnknownRoutes = val)"
                        />
                    </label>
                </div>
                <div class="mt-2 border-t border-border bg-muted/50 px-5 pt-3 pb-5">
                    <div class="text-[11px] font-semibold tracking-wider text-muted-foreground uppercase">
                        Raw data
                    </div>
                    <div class="mt-2 grid grid-cols-3 gap-1.5">
                        <Button
                            v-for="item in [
                                { name: 'routes', url: routesUrl },
                                { name: 'trips', url: tripsUrl },
                                { name: 'shapes', url: shapesUrl },
                                { name: 'stops', url: stopsUrl },
                                { name: 'stop_times', url: stopTimesUrl },
                                { name: 'vehicles', url: apiUrl },
                            ]"
                            :key="item.name"
                            size="sm"
                            variant="outline"
                            class="h-8 bg-background font-mono text-[11px]"
                            @click="downloadDataset(item.name, item.url)"
                        >
                            {{ item.name }}
                        </Button>
                    </div>
                </div>
            </DialogContent>
        </Dialog>
    </section>
</template>
