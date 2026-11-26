import { createRouter, createWebHistory } from 'vue-router';
import { useAuthStore } from '../stores/auth';
import { rememberRedirect } from '../auth/keycloak';

const routes = [
  { path: '/login', name: 'login', component: () => import('../views/LoginView.vue') },
  { path: '/', name: 'trips', component: () => import('../views/TripsView.vue'), meta: { requiresAuth: true } },
  { path: '/join/:token', name: 'join', component: () => import('../views/JoinView.vue'), meta: { requiresAuth: true } },
  {
    path: '/trips/:id',
    component: () => import('../views/TripLayout.vue'),
    meta: { requiresAuth: true },
    children: [
      { path: '', name: 'trip', component: () => import('../views/TripOverview.vue') },
      { path: 'costs', name: 'trip-costs', component: () => import('../views/TripCosts.vue') },
      { path: 'packing', name: 'trip-packing', component: () => import('../views/TripPacking.vue') },
      { path: 'people', name: 'trip-people', component: () => import('../views/TripPeople.vue') },
    ],
  },
];

const router = createRouter({ history: createWebHistory(), routes });

router.beforeEach((to) => {
  const auth = useAuthStore();
  if (to.meta.requiresAuth && !auth.isAuthenticated) {
    rememberRedirect(to.fullPath); // z. B. Einladungslink: nach dem Login dorthin zurück
    return { name: 'login' };
  }
  return true;
});

export default router;
