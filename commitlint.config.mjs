/** @type {import('@commitlint/types').UserConfig} */
// Erzwingt Conventional Commits (feat:, fix:, docs:, refactor:, chore:, …).
// Wird via lefthook (commit-msg-Hook) und in CI geprüft.
export default {
  extends: ['@commitlint/config-conventional'],
  rules: {
    'subject-case': [0], // Erlaubt auch "Sparplan" etc. ohne Kleinschreibung-Zwang
    'header-max-length': [2, 'always', 100],
    // Zeilenlänge im Text ist egal: Beim Squash-Merge zählt der Titel, umgebrochen wird in der Anzeige
    'body-max-line-length': [0],
    'footer-max-line-length': [0],
  },
};
