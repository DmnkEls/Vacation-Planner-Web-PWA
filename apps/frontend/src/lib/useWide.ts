import { readonly, ref, type Ref } from 'vue';

let query: MediaQueryList | undefined;
const wide = ref(false);

/**
 * Computer oder Tablet quer: ab 1024 px (Tailwind `lg`) gibt es Seitenleiste, Reiter der Reise und zwei Spalten. Für
 * alles, was dort anders aufgebaut ist oder nur dort lädt; bloße Abstände und Spalten regelt CSS (`lg:`, `.cols`).
 */
export function useWide(): Readonly<Ref<boolean>> {
  if (!query) {
    query = window.matchMedia('(min-width: 64rem)');
    query.addEventListener('change', (e) => { wide.value = e.matches; });
  }
  wide.value = query.matches;
  return readonly(wide);
}
