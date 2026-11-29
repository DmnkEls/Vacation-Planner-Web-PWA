# Runner im NAS für die CI-Jobs ohne Docker

Die CI-Jobs, die keinen Docker brauchen, laufen auf einem eigenen Runner im NAS (Label `nas`):
Commitlint, Frontend, Screenshots, Backend (Build und Unit-Tests), Security und Infrastruktur.
Jobs mit Docker (Backend-IT, Stack-Smoke-Tests, Images veröffentlichen) laufen auf GitHub.

| Datei | Inhalt |
|---|---|
| `Dockerfile` | Image `runner-vp:full`: Factory-Image plus Compose-Plugin, helm, shellcheck, terraform, k6 und die Playwright-Systempakete. Ohne Docker-Daemon, der Container bleibt unprivilegiert. |
| `portainer-stack.yml` | Der Portainer-Stack `github-runner-vp` (Container `gh-runner-vp`). Die Registrierung liegt im Volume und bleibt beim Neudeployen erhalten. |

## Image neu bauen und ausrollen

1. Auf dem NAS bauen: Portainer → Images → Build a new image, Name `runner-vp:full`, den Inhalt der
   `Dockerfile` einfügen. Das Basis-Image `runner-factory:full` muss dort vorhanden sein.
2. Portainer → Stacks → `github-runner-vp` → Editor: Inhalt von `portainer-stack.yml` → Update the stack.
   Das stellt den Runner neu bereit. Dabei darf kein Job laufen.

Enthalten sind die Werkzeuge für den Infra-Job, damit dieser beim Lauf nichts herunterlädt. Die
Workflows setzen `terraform` und `k6` daher als vorhanden voraus (auf den GitHub-Runnern sind beide
vorinstalliert).
