// Buchung importieren (#114): Die App ist in Android ein Ziel im „Teilen“-Menü (share_target im Manifest). Android
// schickt die geteilte Datei bzw. den Text per POST an /share-target – ohne Anmeldung. Der Service Worker legt alles
// im Cache „vp-share“ ab und öffnet /import; erst die App lädt es mit Token hoch.
const SHARE_CACHE = 'vp-share';

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url);
  if (event.request.method !== 'POST' || url.pathname !== '/share-target') return;
  event.respondWith(
    (async () => {
      try {
        const form = await event.request.formData();
        const cache = await caches.open(SHARE_CACHE);
        const stamp = Date.now();
        const text = [form.get('title'), form.get('text'), form.get('url')]
          .filter((v) => typeof v === 'string' && v.trim())
          .join('\n');
        const files = form.getAll('file').filter((f) => f && typeof f === 'object' && 'size' in f && f.size > 0);
        let n = 0;
        for (const file of files.slice(0, 5)) {
          const headers = {
            'Content-Type': file.type || 'application/octet-stream',
            'X-File-Name': encodeURIComponent(file.name || 'bestaetigung'),
          };
          await cache.put(`/share-inbox/${stamp}-${n++}`, new Response(file, { headers }));
        }
        if (text) {
          await cache.put(`/share-inbox/${stamp}-text`, new Response(text, { headers: { 'Content-Type': 'text/plain; charset=utf-8' } }));
        }
      } catch (e) {
        // nichts Lesbares geteilt – die Import-Seite zeigt dann einfach den leeren Eingang
      }
      return Response.redirect('/import?shared=1', 303);
    })(),
  );
});
