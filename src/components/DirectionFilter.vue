<script setup lang="ts">
defineProps<{
    directionFilter: "all" | "0" | "1";
}>();

const emit = defineEmits<{
    change: [value: "all" | "0" | "1"];
}>();

const options = [
    { value: "all", label: "Both ways" },
    { value: "0", label: "Way" },
    { value: "1", label: "Roundway" },
] as const;
</script>

<template>
    <div
        class="grid grid-cols-3 gap-1 rounded-xl bg-muted p-1"
        role="radiogroup"
        aria-label="Direction"
    >
        <button
            v-for="option in options"
            :key="option.value"
            type="button"
            role="radio"
            :aria-checked="directionFilter === option.value"
            class="h-8 rounded-lg text-xs font-medium transition"
            :class="
                directionFilter === option.value
                    ? 'bg-background text-foreground shadow-sm dark:bg-accent'
                    : 'text-muted-foreground hover:text-foreground'
            "
            @click="emit('change', option.value)"
        >
            {{ option.label }}
        </button>
    </div>
</template>
