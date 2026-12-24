import { createRouter, createWebHistory } from 'vue-router';
import { useAuthStore } from '../stores/auth';
import { login, rememberRedirect } from '../auth/keycloak';
import { listenForBack } from '../lib/sheetStack';

/** Auch für Tests, die die App an einer Route starten (src/test/app.ts). `title` steht im Browser-Tab (lib/pageTitle). */
export const routes = [
  { path: '/login', name: 'login', component: () => import('../views/LoginView.vue') },
  { path: '/', name: 'trips', component: () => import('../views/TripsView.vue'), meta: { requiresAuth: true } },
  { path: '/calendar', name: 'calendar', component: () => import('../views/CalendarView.vue'), meta: { requiresAuth: true, title: 'Kalender', wide: true } },
  { path: '/deadlines', name: 'deadlines', component: () => import('../views/DeadlinesView.vue'), meta: { requiresAuth: true, title: 'Fristen', wide: true } },
  { path: '/leave', name: 'leave', component: () => import('../views/LeaveView.vue'), meta: { requiresAuth: true, title: 'Urlaubstage' } },
  { path: '/more', name: 'more', component: () => import('../views/MoreView.vue'), meta: { requiresAuth: true, title: 'Mehr' } },
  { path: '/packing-templates', name: 'packing-templates', component: () => import('../views/PackingTemplatesView.vue'), meta: { requiresAuth: true, title: 'Packlisten-Vorlagen' } },
  { path: '/benachrichtigungen', name: 'notifications', component: () => import('../views/NotificationsView.vue'), meta: { requiresAuth: true, title: 'Benachrichtigungen' } },
  { path: '/zuhause', name: 'home-address', component: () => import('../views/HomeAddressView.vue'), meta: { requiresAuth: true, title: 'Meine Adresse' } },
  { path: '/erinnerungen', name: 'reminders', component: () => import('../views/ReminderSettingsView.vue'), meta: { requiresAuth: true, title: 'Erinnerungen' } },
  { path: '/import', name: 'import', component: () => import('../views/ImportView.vue'), meta: { requiresAuth: true, title: 'Buchung importieren' } },
  { path: '/import/:importId', name: 'import-review', component: () => import('../views/ImportReviewView.vue'), meta: { requiresAuth: true, title: 'Buchung prüfen' } },
  { path: '/welt', name: 'world', component: () => import('../views/WorldView.vue'), meta: { requiresAuth: true, title: 'Welt' } },
  { path: '/jetzt', name: 'now', component: () => import('../views/NowView.vue'), meta: { requiresAuth: true, title: 'Jetzt' } },
  { path: '/packing/shared/:token', name: 'packing-shared', component: () => import('../views/PackingSharedView.vue'), meta: { requiresAuth: true, title: 'Geteilte Packliste' } },
  { path: '/join/:token', name: 'join', component: () => import('../views/JoinView.vue'), meta: { requiresAuth: true, title: 'Einladung' } },
  {
    path: '/trips/:id',
    component: () => import('../views/TripLayout.vue'),
    meta: { requiresAuth: true, wide: true }, // wide: am Computer die ganze Breite neben der Seitenleiste (App.vue)
    children: [
      { path: '', name: 'trip', component: () => import('../views/TripOverview.vue') },
      { path: 'costs', name: 'trip-costs', component: () => import('../views/TripCosts.vue') },
      { path: 'accommodation', name: 'trip-accommodation', component: () => import('../views/TripAccommodation.vue') },
      { path: 'routes', name: 'trip-routes', component: () => import('../views/TripRoutes.vue') },
      { path: 'deadlines', name: 'trip-deadlines', component: () => import('../views/TripDeadlines.vue') },
      { path: 'packing', name: 'trip-packing', component: () => import('../views/TripPacking.vue') },
      { path: 'people', name: 'trip-people', component: () => import('../views/TripPeople.vue') },
      { path: 'map', name: 'trip-map', component: () => import('../views/TripMap.vue') },
      { path: 'activities', name: 'trip-activities', component: () => import('../views/TripActivities.vue') },
      { path: 'heute', name: 'trip-today', component: () => import('../views/TripToday.vue'), meta: { wide: false } },
    ],
  },
  { path: '/:pathMatch(.*)*', name: 'not-found', component: () => import('../views/NotFoundView.vue'), meta: { requiresAuth: true, title: 'Seite nicht gefunden' } },
];

listenForBack(); // vor createWebHistory, sonst sieht der Router „Zurück“ aus einem Dialog zuerst
const router = createRouter({ history: createWebHistory(), routes });

router.beforeEach((to) => {
  const auth = useAuthStore();
  if (auth.isAuthenticated) return true;

  if (!auth.initError) {
    // Nicht angemeldet: direkt zur Anmeldung bei Keycloak. Sie ist im Design der App und enthält
    // Claim und Hinweise, eine eigene Landing-Seite davor entfällt.
    if (to.meta.requiresAuth) rememberRedirect(to.fullPath); // z. B. Einladungslink: nach dem Login dorthin zurück
    login();
    return false;
  }

  // Keycloak war nicht erreichbar: die eigene Seite zeigt den Hinweis und einen erneuten Versuch.
  return to.name === 'login' ? true : { name: 'login' };
});

export default router;
