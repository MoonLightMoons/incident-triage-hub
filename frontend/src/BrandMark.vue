<script setup lang="ts">
withDefaults(defineProps<{ size?: number }>(), { size: 32 })
</script>
<template>
  <svg
    class="brand-mark"
    :width="size"
    :height="size"
    viewBox="0 0 36 36"
    fill="none"
    aria-hidden="true"
  >
    <defs>
      <linearGradient id="triage-mark-bg" x1="2" y1="2" x2="34" y2="34" gradientUnits="userSpaceOnUse">
        <stop stop-color="#0b2c46" />
        <stop offset="1" stop-color="#0369a1" />
      </linearGradient>
    </defs>
    <rect width="36" height="36" rx="10" fill="url(#triage-mark-bg)" />
    <circle cx="18" cy="18" r="11" stroke="#7dd3fc" stroke-opacity="0.32" stroke-width="1.25" />
    <path d="M18 7A11 11 0 0 1 29 18" stroke="#bae6fd" stroke-width="1.8" stroke-linecap="round" />
    <circle cx="18" cy="18" r="6.2" stroke="#e0f2fe" stroke-opacity="0.55" stroke-width="1.25" />
    <path d="M18 18L25.2 10.8" stroke="#ffffff" stroke-width="1.8" stroke-linecap="round" />
    <circle cx="18" cy="18" r="2.3" fill="#38bdf8" stroke="#ffffff" stroke-width="1.2" />
  </svg>
</template>
