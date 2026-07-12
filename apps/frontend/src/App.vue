<script setup lang="ts">
import { RouterView, useRouter } from 'vue-router';
import { useAuthStore } from './stores/auth';
import { login, logout } from './auth/keycloak';

const auth = useAuthStore();
const router = useRouter();

function onAuth() {
  if (auth.isAuthenticated) {
    logout();
  } else {
    login();
  }
}
</script>

<template>
  <div class="mx-auto flex min-h-dvh max-w-3xl flex-col px-4 pb-[calc(1rem+var(--safe-bottom))]">
    <header class="flex items-center justify-between py-4">
      <h1 class="text-xl font-bold text-teal-700">🌴 Vacation Planner</h1>
      <div class="flex items-center gap-2 text-sm">
        <span v-if="auth.username" class="text-slate-500">{{ auth.username }}</span>
        <button
          class="rounded-lg bg-teal-600 px-3 py-2 text-white"
          @click="onAuth"
        >
          {{ auth.isAuthenticated ? 'Abmelden' : 'Anmelden' }}
        </button>
      </div>
    </header>

    <main class="flex-1">
      <RouterView />
    </main>

    <footer class="pt-4 text-center text-xs text-slate-400">
      Vacation Planner · Mobile-First PWA · {{ new Date().getFullYear() }}
    </footer>
  </div>
</template>
