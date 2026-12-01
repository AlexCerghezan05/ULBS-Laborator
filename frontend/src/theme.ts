// D-068: tema aleasă de utilizator (Luminos / Întunecat / Ca sistemul), salvată în browser.
// La încărcare o aplică public/theme-init.js, înaintea primei afișări; aici o schimbă comutatorul.
// Tokenii pentru ambele teme sunt în tokens.css (data-theme pe <html>, D-025).

export type ThemeChoice = 'light' | 'dark' | 'system';
export const THEME_KEY = 'p21-theme';

export type ThemeStorage = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>;
export type Root = { setAttribute(name: string, value: string): void; removeAttribute(name: string): void };

/** localStorage, sau null când browserul nu-l dă (de ex. cookie-uri blocate). */
function browserStorage(): ThemeStorage | null {
  try {
    return window.localStorage;
  } catch {
    return null;
  }
}

export function readTheme(storage: ThemeStorage | null = browserStorage()): ThemeChoice {
  try {
    const t = storage?.getItem(THEME_KEY);
    return t === 'light' || t === 'dark' ? t : 'system';
  } catch {
    return 'system';
  }
}

/** „Ca sistemul” șterge cheia. Fără acces la stocare, alegerea ține doar până la reîncărcare. */
export function saveTheme(choice: ThemeChoice, storage: ThemeStorage | null = browserStorage()): void {
  try {
    if (choice === 'system') storage?.removeItem(THEME_KEY);
    else storage?.setItem(THEME_KEY, choice);
  } catch {
    // Stocare plină sau interzisă: tema se aplică oricum în pagina curentă.
  }
}

export function applyTheme(choice: ThemeChoice, root: Root = document.documentElement): void {
  if (choice === 'system') root.removeAttribute('data-theme');
  else root.setAttribute('data-theme', choice);
}
