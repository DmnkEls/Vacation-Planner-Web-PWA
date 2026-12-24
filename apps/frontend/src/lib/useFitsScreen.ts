// Setzt die Klasse „fits“ auf <html>, solange die Seite ganz auf den Bildschirm passt. In der installierten App bleibt sie
// dann beim Wischen stehen (style.css); längere Seiten verhalten sich wie gewohnt.
import { onMounted, onUnmounted } from 'vue';

/** So viel fehlt mindestens, wenn die Bildschirmtastatur offen ist. */
const KEYBOARD = 100;

export function useFitsScreen() {
  const root = document.documentElement;
  // Tastatur offen oder Seite vergrößert: Der sichtbare Ausschnitt ist kleiner als die Seite und muss sich schieben lassen.
  const cropped = () => {
    const view = window.visualViewport;
    return !!view && (view.scale > 1.01 || view.height < window.innerHeight - KEYBOARD);
  };
  // Höhe des Inhalts (body), nicht der Seite: <html> ist mindestens so hoch wie der Bildschirm, den das Gerät meldet.
  const check = () => root.classList.toggle('fits', document.body.scrollHeight <= window.innerHeight && !cropped());
  let observer: ResizeObserver | null = null;
  onMounted(() => {
    check();
    window.addEventListener('resize', check);
    window.visualViewport?.addEventListener('resize', check);
    if (typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(check);
      observer.observe(document.body);
    }
  });
  onUnmounted(() => {
    window.removeEventListener('resize', check);
    window.visualViewport?.removeEventListener('resize', check);
    observer?.disconnect();
  });
}
