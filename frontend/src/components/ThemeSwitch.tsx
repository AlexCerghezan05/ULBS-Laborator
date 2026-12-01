import { useRef, useState, type KeyboardEvent } from 'react';
import { applyTheme, readTheme, saveTheme, type ThemeChoice } from '../theme';
import { MonitorIcon, MoonIcon, SunIcon } from '../icons';

// Comutatorul de temă (D-068, mocks/DS-p21-users.html): în antet și pe login. Un radiogroup cu trei
// butoane cu pictogramă; săgețile mută alegerea, ca la orice grup de opțiuni.

const OPTIONS: { value: ThemeChoice; label: string; icon: () => React.JSX.Element }[] = [
  { value: 'light', label: 'Temă luminoasă', icon: SunIcon },
  { value: 'dark', label: 'Temă întunecată', icon: MoonIcon },
  { value: 'system', label: 'Ca sistemul', icon: MonitorIcon },
];

export default function ThemeSwitch() {
  const [choice, setChoice] = useState<ThemeChoice>(() => readTheme());
  const refs = useRef<(HTMLButtonElement | null)[]>([]);

  function pick(value: ThemeChoice) {
    setChoice(value);
    saveTheme(value);
    applyTheme(value);
  }

  function onKeyDown(e: KeyboardEvent, index: number) {
    const step = e.key === 'ArrowRight' || e.key === 'ArrowDown' ? 1 : e.key === 'ArrowLeft' || e.key === 'ArrowUp' ? -1 : 0;
    if (!step) return;
    e.preventDefault();
    const next = (index + step + OPTIONS.length) % OPTIONS.length;
    pick(OPTIONS[next].value);
    refs.current[next]?.focus();
  }

  return (
    <div className="theme" role="radiogroup" aria-label="Temă">
      {OPTIONS.map((o, i) => (
        <button
          key={o.value} ref={(el) => { refs.current[i] = el; }} type="button" role="radio"
          aria-checked={choice === o.value} aria-label={o.label} title={o.label}
          tabIndex={choice === o.value ? 0 : -1}
          onClick={() => pick(o.value)} onKeyDown={(e) => onKeyDown(e, i)}
        >
          <o.icon />
        </button>
      ))}
    </div>
  );
}
