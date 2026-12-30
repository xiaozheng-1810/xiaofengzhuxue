<script setup lang="ts">
defineProps<{ name: string }>()
const paths: Record<string, string> = {
  '/center-dashboard': 'M3 10l9-7 9 7v10H15v-6H9v6H3Z',
  '/employer-dashboard': 'M3 10l9-7 9 7v10H15v-6H9v6H3Z',
  '/todos': 'M5 3h14l3 10v7H2v-7z M2 13h6l2 3h4l2-3h6 M8 8h8',
  '/messages': 'M4 17h16l-2-4V9a6 6 0 0 0-12 0v4Z M10 20q2 2 4 0',
  '/profile': 'M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0 M4 21a8 7 0 0 1 16 0',
  '/settings': 'M4 7h5m6 0h5M4 17h9m6 0h1M15 7a3 3 0 1 1-6 0 3 3 0 1 1 6 0 M19 17a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  '/reports': 'M3 3v18h18M8 16v-5m5 5V5m5 11V8',
  '/posts': 'M3 7h18v13H3z M8 7V4h8v3 M3 11l9 2 9-2 M12 12v3',
  '/post-reviews': 'M5 4h14v16H5zM9 2h6v4H9zM8 13l3 3 5-6',
  '/qualification': 'M3 21h18M6 21V4h12v17M9 8h1m4 0h1m-6 4h1m4 0h1m-4 8v-4h2v4',
  '/qualifications': 'M12 2l8 3v6q0 7-8 11-8-4-8-11V5zM8 11l3 3 5-6',
  '/work-hours': 'M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 6v6l4 2',
  '/settlements': 'M4 4h16v16H4z M9 8l3 4 3-4 M9 12h6m-6 3h6m-3-3v5',
  '/attendance': 'M4 5h16v15H4z M8 3v4m8-4v4M4 10h16 M9 15l2 2 4-4',
  '/policy-documents': 'M2 4q5-1 10 2 5-3 10-2v15q-5-1-10 2-5-3-10-2zM12 6v15',
  '/business-rules': 'M3 4h18v16H3z M7 8h10m-10 4h10m-10 4h4',
  '/locations': 'M20 10q0 5-8 12-8-7-8-12a8 8 0 0 1 16 0M15 10a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  '/runtime': 'M2 13h5l3-9 4 16 3-7h5',
  '/audit-logs': 'M3 11a9 9 0 1 1 2 7M3 5v6h5m4-4v5l4 2',
  '/dictionaries/colleges': 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  logout: 'M11 4H4v16h7M9 12h12m-5-5 5 5-5 5',
  menu: 'M3 5h18M3 12h18M3 19h18',
  next: 'M9 5l7 7-7 7',
  add: 'M4 12h16M12 4v16',
}
</script>

<template>
  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.75"
    stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
    <path :d="paths[name] || paths.menu" />
  </svg>
</template>
