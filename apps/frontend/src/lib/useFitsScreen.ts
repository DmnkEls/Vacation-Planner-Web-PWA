// Setzt die Klasse „fits“ auf <html>, solange die Seite ganz auf den Bildschirm passt. In der installierten App auf dem
// iPhone federt sie dann beim Wischen nicht nach (style.css); längere Seiten verhalten sich wie gewohnt.
import { onMounted, onUnmounted } from 'vue';

export function useFitsScreen() {
  const root = document.documentElement;
  const check = () => root.classList.toggle('fits', root.scrollHeight <= window.innerHeight);
  let observer: ResizeObserver | null = null;
  onMounted(() => {
    check();
    window.addEventListener('resize', check);
    if (typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(check);
      observer.observe(document.body);
    }
  });
  onUnmounted(() => {
    window.removeEventListener('resize', check);
    observer?.disconnect();
  });
}
