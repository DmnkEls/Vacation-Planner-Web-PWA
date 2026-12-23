// @vitest-environment happy-dom
import { expect, it, vi } from 'vitest';

vi.mock('../config', () => import('../test/mockConfig'));

it('meldet sich für „Zurück“ aus Dialogen vor dem Router an', async () => {
  const add = vi.spyOn(window, 'addEventListener');
  await import('./index');
  const names = add.mock.calls.filter(([type]) => type === 'popstate').map(([, f]) => (f as { name: string }).name);
  expect(names[0]).toBe('onPopState');
  expect(names.length).toBeGreaterThan(1);
});
