import { describe, expect, it } from 'vitest';
import { swipeDecision } from './swipe';

describe('swipeDecision', () => {
  it('erkennt weites waagerechtes Wischen', () => {
    expect(swipeDecision(-120, 5)).toBe('left');
    expect(swipeDecision(120, -10)).toBe('right');
  });
  it('ignoriert kurze Wege', () => {
    expect(swipeDecision(-60, 0)).toBeNull();
  });
  it('ignoriert überwiegend senkrechte Bewegungen (Scrollen)', () => {
    expect(swipeDecision(-100, 90)).toBeNull();
    expect(swipeDecision(100, -80)).toBeNull();
  });
});
