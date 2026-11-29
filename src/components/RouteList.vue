<script setup lang="ts">
import { Check, Star } from "lucide-vue-next";
import { readableTextOn } from "@/lib/utils";

type Route = {
    route_id: number;
    route_short_name: string;
    route_long_name: string;
    route_color: string;
    route_type: number;
    route_desc: string;
};

const props = defineProps<{
    routes: Route[];
    filteredRoutes: Route[];
    unknownRouteIds: number[];
    isTouchUi: boolean;
    isRouteSelected: (routeId: number) => boolean;
    isRouteFavorite: (routeId: number) => boolean;
    toggleRouteSelection: (
        routeId: number,
        checked: boolean | "indeterminate",
    ) => void;
    toggleFavoriteRoute: (routeId: number) => void;
    idPrefix?: string;
    shouldShowUnknownRoutes: boolean;
    getRouteColor?: (routeId: number) => string;
    loading?: boolean;
}>();

const toggleRoute = (routeId: number) => {
    props.toggleRouteSelection(routeId, !props.isRouteSelected(routeId));
};

const badgeStyle = (route: Route) => {
    const bg =
        props.getRouteColor?.(route.route_id) ??
        (route.route_color
            ? route.route_color.startsWith("#")
                ? route.route_color
                : `#${route.route_color}`
            : "#1f2430");
    return { backgroundColor: bg, color: readableTextOn(bg) };
};
</script>

<template>
    <div class="flex flex-col gap-0.5">
        <template v-if="routes.length === 0">
            <div
                v-if="loading"
                class="flex flex-col gap-1.5 px-2 pt-1"
                aria-hidden="true"
            >
                <div v-for="n in 8" :key="n" class="flex items-center gap-3 py-1.5">
                    <div class="size-10 animate-pulse rounded-xl bg-muted" />
                    <div class="h-3 flex-1 animate-pulse rounded bg-muted" :style="{ maxWidth: `${50 + ((n * 37) % 40)}%` }" />
                </div>
            </div>
            <div v-else class="px-3 py-10 text-center text-sm text-muted-foreground">
                No routes loaded yet.
            </div>
        </template>
        <div
            v-else-if="filteredRoutes.length === 0"
            class="px-3 py-10 text-center text-sm text-muted-foreground"
        >
            Nothing matches your search.
        </div>

        <div
            v-for="route in filteredRoutes"
            :key="route.route_id"
            role="button"
            tabindex="0"
            :aria-pressed="isRouteSelected(route.route_id)"
            class="group relative flex cursor-pointer items-center gap-3 rounded-xl px-2 py-1.5 text-left transition-colors outline-none focus-visible:ring-2 focus-visible:ring-ring"
            :class="
                isRouteSelected(route.route_id)
                    ? 'bg-accent'
                    : !isTouchUi
                      ? 'hover:bg-accent/60'
                      : 'active:bg-accent/60'
            "
            @click="toggleRoute(route.route_id)"
            @keydown.enter.prevent="toggleRoute(route.route_id)"
            @keydown.space.prevent="toggleRoute(route.route_id)"
        >
            <div
                class="relative grid h-10 min-w-10 shrink-0 place-items-center rounded-xl px-1.5 text-[13px] font-bold tracking-tight"
                :style="badgeStyle(route)"
            >
                {{ route.route_short_name }}
                <span
                    v-if="isRouteSelected(route.route_id)"
                    class="absolute -right-1 -bottom-1 grid size-4 place-items-center rounded-full bg-primary text-primary-foreground ring-2 ring-sidebar"
                >
                    <Check class="size-2.5" stroke-width="3.5" />
                </span>
            </div>

            <div class="min-w-0 flex-1">
                <div
                    class="line-clamp-2 text-[13px] leading-snug"
                    :class="
                        isRouteSelected(route.route_id)
                            ? 'font-semibold text-foreground'
                            : 'font-medium text-foreground/85'
                    "
                >
                    {{ route.route_long_name || route.route_desc || `Route ${route.route_short_name}` }}
                </div>
            </div>

            <button
                type="button"
                class="grid size-8 shrink-0 place-items-center rounded-lg transition"
                :class="[
                    isRouteFavorite(route.route_id)
                        ? 'text-amber-400'
                        : isTouchUi
                          ? 'text-muted-foreground/40'
                          : 'text-muted-foreground/0 group-hover:text-muted-foreground/60 hover:!text-amber-400 focus-visible:text-muted-foreground',
                ]"
                :aria-label="
                    isRouteFavorite(route.route_id)
                        ? `Remove ${route.route_short_name} from favourites`
                        : `Add ${route.route_short_name} to favourites`
                "
                :aria-pressed="isRouteFavorite(route.route_id)"
                @click.stop="toggleFavoriteRoute(route.route_id)"
                @keydown.enter.stop
                @keydown.space.stop
            >
                <Star
                    class="size-4"
                    :class="isRouteFavorite(route.route_id) ? 'fill-amber-400' : ''"
                />
            </button>
        </div>

        <template v-if="shouldShowUnknownRoutes && unknownRouteIds.length > 0">
            <div
                class="mt-3 px-2 pb-1 text-[11px] font-semibold tracking-wider text-muted-foreground uppercase"
            >
                Unknown routes
            </div>
            <button
                v-for="routeId in unknownRouteIds"
                :key="`unknown-${routeId}`"
                type="button"
                class="flex items-center gap-3 rounded-xl px-2 py-1.5 text-left transition-colors"
                :class="
                    isRouteSelected(routeId)
                        ? 'bg-accent'
                        : !isTouchUi
                          ? 'hover:bg-accent/60'
                          : ''
                "
                @click="toggleRoute(routeId)"
            >
                <div
                    class="grid h-10 min-w-10 shrink-0 place-items-center rounded-xl border border-dashed border-muted-foreground/40 px-1.5 text-[13px] font-bold text-muted-foreground"
                >
                    {{ routeId }}
                </div>
                <div class="text-[13px] text-muted-foreground">Not in schedule</div>
            </button>
        </template>
    </div>
</template>
