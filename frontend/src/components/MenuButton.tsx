import { useCallback, useId, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { useDismiss } from '../hooks/useDismiss';

export interface MenuItem<T extends string> {
  value: T;
  label: ReactNode;
  disabled?: boolean;
}

interface MenuButtonProps<T extends string> {
  /** Accessible name of the trigger, e.g. "Change status of N-12". */
  label: string;
  children: ReactNode;
  items: MenuItem<T>[];
  onSelect: (value: T) => void;
  disabled?: boolean;
  className?: string;
}

/** WAI-ARIA menu button: arrow keys, Home/End, Escape returns focus to the trigger. */
export function MenuButton<T extends string>({
  label,
  children,
  items,
  onSelect,
  disabled,
  className,
}: MenuButtonProps<T>) {
  const [open, setOpen] = useState(false);
  const wrapperRef = useRef<HTMLDivElement>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const itemRefs = useRef<(HTMLButtonElement | null)[]>([]);
  const menuId = useId();

  const close = useCallback((returnFocus: boolean) => {
    setOpen(false);
    if (returnFocus) buttonRef.current?.focus();
  }, []);
  const onDismiss = useCallback(
    (reason: 'escape' | 'outside') => close(reason === 'escape'),
    [close],
  );
  useDismiss(wrapperRef, open, onDismiss);

  const enabledIndexes = items.flatMap((item, i) => (item.disabled ? [] : [i]));
  const focusItem = (index: number | undefined) => {
    if (index !== undefined) itemRefs.current[index]?.focus();
  };

  const openMenu = (focus: 'first' | 'last') => {
    setOpen(true);
    requestAnimationFrame(() =>
      focusItem(focus === 'first' ? enabledIndexes[0] : enabledIndexes[enabledIndexes.length - 1]),
    );
  };

  const onButtonKeyDown = (e: KeyboardEvent<HTMLButtonElement>) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      openMenu(e.key === 'ArrowDown' ? 'first' : 'last');
    }
  };

  const onMenuKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
    const current = itemRefs.current.findIndex((el) => el === document.activeElement);
    const pos = enabledIndexes.indexOf(current);
    const move = (delta: number) => {
      const n = enabledIndexes.length;
      focusItem(enabledIndexes[(pos + delta + n) % n]);
    };
    switch (e.key) {
      case 'ArrowDown':
        e.preventDefault();
        move(1);
        break;
      case 'ArrowUp':
        e.preventDefault();
        move(-1);
        break;
      case 'Home':
        e.preventDefault();
        focusItem(enabledIndexes[0]);
        break;
      case 'End':
        e.preventDefault();
        focusItem(enabledIndexes[enabledIndexes.length - 1]);
        break;
      case 'Tab':
        close(false);
        break;
    }
  };

  return (
    <div className={`menu ${className ?? ''}`} ref={wrapperRef}>
      <button
        ref={buttonRef}
        type="button"
        className="btn btn--small"
        aria-label={label}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-controls={open ? menuId : undefined}
        disabled={disabled}
        onClick={() => (open ? close(false) : openMenu('first'))}
        onKeyDown={onButtonKeyDown}
      >
        {children}
      </button>
      {open && (
        <div
          id={menuId}
          role="menu"
          aria-label={label}
          className="menu__list"
          onKeyDown={onMenuKeyDown}
        >
          {items.map((item, i) => (
            <button
              key={item.value}
              ref={(el) => {
                itemRefs.current[i] = el;
              }}
              type="button"
              role="menuitem"
              tabIndex={-1}
              className="menu__item"
              disabled={item.disabled}
              onClick={() => {
                close(true);
                onSelect(item.value);
              }}
            >
              {item.label}
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
