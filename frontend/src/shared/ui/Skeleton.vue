<script setup lang="ts">
withDefaults(
  defineProps<{ width?: string; height?: string; radius?: string }>(),
  {
    width: '100%',
    height: '14px',
    radius: '6px',
  },
)
</script>

<template>
  <div
    class="relative overflow-hidden bg-[var(--bg-subtle)]"
    :style="{ width, height, borderRadius: radius }"
  >
    <div
      class="absolute inset-0"
      style="
        background: linear-gradient(
          90deg,
          transparent,
          var(--bg-hover),
          transparent
        );
        animation: shimmer 1.6s infinite;
      "
    />
  </div>
</template>
