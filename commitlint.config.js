/** @type {import('@commitlint/types').UserConfig} */
// Erzwingt Conventional Commits (feat:, fix:, docs:, refactor:, chore:, …).
// Wird via lefthook (commit-msg-Hook) und in CI geprüft.
module.exports = {
  extends: ['@commitlint/config-conventional'],
  rules: {
    'subject-case': [0], // Erlaubt auch "Sparplan" etc. ohne Kleinschreibung-Zwang
    'header-max-length': [2, 'always', 100],
  },
};
