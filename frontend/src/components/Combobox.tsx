import { useEffect, useId, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';

// Câmp de căutare cu listă de sugestii (WAI-ARIA combobox cu listbox): săgețile aleg, Enter
// confirmă, Escape închide. Căutarea o face apelantul (search), după o pauză scurtă la scriere.

type Props<T> = {
  id: string;
  value: string;
  onChange: (text: string) => void;
  search: (text: string) => Promise<T[]>;
  onPick: (item: T) => void;
  render: (item: T) => ReactNode;
  itemKey: (item: T) => string | number;
  minChars?: number;
  placeholder?: string;
  className?: string;
  invalid?: boolean;
  describedBy?: string;
  label?: string;
  multiline?: boolean;
  icon?: ReactNode;
};

export default function Combobox<T>(props: Props<T>) {
  const { id, value, onChange, search, onPick, render, itemKey, minChars = 1 } = props;
  const listId = useId();
  const [items, setItems] = useState<T[]>([]);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  const [typed, setTyped] = useState(false);
  const seq = useRef(0);

  useEffect(() => {
    if (!typed || value.trim().length < minChars) {
      setItems([]);
      setOpen(false);
      return;
    }
    const n = ++seq.current;
    const t = setTimeout(() => {
      search(value.trim())
        .then((found) => {
          if (n !== seq.current) return;
          setItems(found);
          setOpen(found.length > 0);
          setActive(-1);
        })
        .catch(() => n === seq.current && setOpen(false));
    }, 250);
    return () => clearTimeout(t);
  }, [value, typed, minChars, search]);

  function pick(item: T) {
    setTyped(false);
    setOpen(false);
    onPick(item);
  }

  function onKeyDown(e: KeyboardEvent) {
    if (!open) return;
    if (e.key === 'ArrowDown') { e.preventDefault(); setActive((a) => Math.min(items.length - 1, a + 1)); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); setActive((a) => Math.max(0, a - 1)); }
    else if (e.key === 'Enter' && active >= 0) { e.preventDefault(); pick(items[active]); }
    else if (e.key === 'Escape') { e.preventDefault(); setOpen(false); }
  }

  const common = {
    id,
    className: `input${props.invalid ? ' has-error' : ''}`,
    role: 'combobox',
    'aria-expanded': open,
    'aria-controls': listId,
    'aria-autocomplete': 'list' as const,
    'aria-activedescendant': open && active >= 0 ? `${listId}-${active}` : undefined,
    'aria-invalid': props.invalid || undefined,
    'aria-describedby': props.describedBy,
    'aria-label': props.label,
    placeholder: props.placeholder,
    autoComplete: 'off',
    value,
    onKeyDown,
    onBlur: () => setTimeout(() => setOpen(false), 150),
  };

  return (
    <div className={`combo ${props.icon ? 'input-icon' : ''} ${props.className ?? ''}`}>
      {props.icon}
      {props.multiline
        ? <textarea rows={1} {...common} onChange={(e) => { setTyped(true); onChange(e.target.value); }} />
        : <input {...common} onChange={(e) => { setTyped(true); onChange(e.target.value); }} />}
      <ul id={listId} role="listbox" className="combo-list" hidden={!open}>
        {items.map((item, i) => (
          <li key={itemKey(item)} id={`${listId}-${i}`} role="option" aria-selected={i === active}
            onMouseDown={(e) => { e.preventDefault(); pick(item); }}>
            {render(item)}
          </li>
        ))}
      </ul>
    </div>
  );
}
