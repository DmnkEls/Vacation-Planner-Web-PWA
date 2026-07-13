<script setup lang="ts">
import { RouterView } from 'vue-router';
import { useAuthStore } from './stores/auth';
import { login, logout } from './auth/keycloak';

const auth = useAuthStore();
</script>

<template>
  <div class="mx-auto flex min-h-dvh max-w-2xl flex-col px-5 pb-[calc(2rem+var(--safe-bottom))]">
    <header class="flex items-center justify-between border-b border-line py-4">
      <div class="flex items-center gap-2.5">
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <path d="M12 2.5c3.6 0 6.5 2.9 6.5 6.5 0 4.6-6.5 12.5-6.5 12.5S5.5 13.6 5.5 9c0-3.6 2.9-6.5 6.5-6.5Z"
                stroke="currentColor" class="text-accent" stroke-width="1.5" />
          <circle cx="12" cy="9" r="2.2" class="fill-accent" />
        </svg>
        <span class="text-[15px] font-semibold tracking-tight">Vacation Planner</span>
      </div>
      <button
        v-if="auth.isAuthenticated"
        class="rounded-[10px] border border-line bg-white px-3.5 py-2 text-[13px] font-medium text-ink transition-colors hover:bg-canvas"
        @click="logout()"
      >
        Abmelden
      </button>
    </header>

    <main class="flex-1 py-8">
      <RouterView />
    </main>

    <footer class="border-t border-line pt-5 text-center text-[12px] text-muted">
      Vacation Planner · Mobile-First PWA · {{ new Date().getFullYear() }}
    </footer>
  </div>
</template>
