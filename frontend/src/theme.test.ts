import { describe, expect, it } from 'vitest';
import { applyTheme, readTheme, saveTheme, THEME_KEY, type Root, type ThemeStorage } from './theme';

function memory(initial: Record<string, string> = {}): ThemeStorage & { data: Record<string, string> } {
  const data = { ...initial };
  return {
    data,
    getItem: (k) => (k in data ? data[k] : null),
    setItem: (k, v) => { data[k] = v; },
    removeItem: (k) => { delete data[k]; },
  };
}

const throwing: ThemeStorage = {
  getItem: () => { throw new Error('SecurityError'); },
  setItem: () => { throw new Error('QuotaExceededError'); },
  removeItem: () => { throw new Error('SecurityError'); },
};

function root(): Root & { attrs: Record<string, string> } {
  const attrs: Record<string, string> = {};
  return {
    attrs,
    setAttribute: (k, v) => { attrs[k] = v; },
    removeAttribute: (k) => { delete attrs[k]; },
  };
}

describe('readTheme (D-068)', () => {
  it('is „Ca sistemul” when nothing is saved', () => {
    expect(readTheme(memory())).toBe('system');
  });
  it('reads a saved light or dark choice', () => {
    expect(readTheme(memory({ [THEME_KEY]: 'light' }))).toBe('light');
    expect(readTheme(memory({ [THEME_KEY]: 'dark' }))).toBe('dark');
  });
  it('ignores an unknown value', () => {
    expect(readTheme(memory({ [THEME_KEY]: 'blue' }))).toBe('system');
  });
  it('falls back to „Ca sistemul” when storage throws or is missing', () => {
    expect(readTheme(throwing)).toBe('system');
    expect(readTheme(null)).toBe('system');
  });
});

describe('saveTheme', () => {
  it('saves light and dark, and removes the key for „Ca sistemul”', () => {
    const s = memory();
    saveTheme('dark', s);
    expect(s.data[THEME_KEY]).toBe('dark');
    saveTheme('system', s);
    expect(THEME_KEY in s.data).toBe(false);
  });
  it('does not throw when storage is unavailable', () => {
    expect(() => saveTheme('light', throwing)).not.toThrow();
    expect(() => saveTheme('light', null)).not.toThrow();
  });
});

describe('applyTheme', () => {
  it('sets data-theme for light and dark and removes it for „Ca sistemul”', () => {
    const r = root();
    applyTheme('light', r);
    expect(r.attrs['data-theme']).toBe('light');
    applyTheme('dark', r);
    expect(r.attrs['data-theme']).toBe('dark');
    applyTheme('system', r);
    expect('data-theme' in r.attrs).toBe(false);
  });
});
