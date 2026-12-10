import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Combobox, ScrollArea, useVirtualizedCombobox } from '@mantine/core';
import { IconChevronDown, IconSearch } from '@tabler/icons-react';
import { useVirtualizer } from '@tanstack/react-virtual';
import clsx from 'clsx';
import type { ReactNode } from 'react';
import { useMemo, useState } from 'react';
import { useFormat } from '~/shared/format/use-format';
import { normalizeSearchText } from '~/shared/utils/search';
import { APP_LAYERS } from '~/theme/tokens';
import type { TradeSide } from './store';
import styles from './trade-modal.module.css';

export interface SelectableAsset {
  id: string;
  symbol: string;
  name: string;
  marketCode: string;
  type: string;
  supportedCurrencies: string[];
  lastPrice?: number;
  heldQuantity?: number;
  currencyCode: string;
}

const OPTION_HEIGHT = 44;

export function AssetPicker({
  assets,
  selected,
  side,
  loading,
  error,
  onRetry,
  disabled,
  leading,
  onSelect,
  autoFocus
}: {
  assets: SelectableAsset[];
  selected?: SelectableAsset;
  side: TradeSide;
  loading?: boolean;
  error?: boolean;
  onRetry?: () => void;
  disabled?: boolean;
  leading?: ReactNode;
  onSelect: (asset: SelectableAsset) => void;
  autoFocus?: boolean;
}) {
  const { t } = useLingui();
  const format = useFormat();
  const [opened, setOpened] = useState(false);
  const [search, setSearch] = useState('');
  const [selectedOptionIndex, setSelectedOptionIndex] = useState(-1);
  const [scrollParent, setScrollParent] = useState<HTMLDivElement | null>(null);

  const filtered = useMemo(() => {
    const query = normalizeSearchText(search.trim());
    if (!query) return assets;

    const startsWith: SelectableAsset[] = [];
    const contains: SelectableAsset[] = [];
    for (const item of assets) {
      const sym = normalizeSearchText(item.symbol);
      if (sym.startsWith(query)) startsWith.push(item);
      else if (
        sym.includes(query) ||
        normalizeSearchText(item.name).includes(query) ||
        normalizeSearchText(item.marketCode).includes(query)
      ) {
        contains.push(item);
      }
    }
    return [...startsWith, ...contains];
  }, [assets, search]);

  const virtualizer = useVirtualizer({
    count: filtered.length,
    getScrollElement: () => scrollParent,
    estimateSize: () => OPTION_HEIGHT,
    overscan: 5
  });

  function submitIndex(index: number) {
    const item = filtered[index];
    if (!item) return;
    onSelect(item);
    combobox.closeDropdown();
    combobox.focusTarget();
  }

  const combobox = useVirtualizedCombobox({
    opened,
    onOpenedChange: setOpened,
    onDropdownOpen: () => {
      setSelectedOptionIndex(filtered.length > 0 ? 0 : -1);
      combobox.focusSearchInput();
    },
    onDropdownClose: () => {
      setSearch('');
      setSelectedOptionIndex(-1);
    },
    isOptionDisabled: () => false,
    totalOptionsCount: filtered.length,
    getOptionId: (index) => filtered[index]?.id ?? null,
    selectedOptionIndex,
    setSelectedOptionIndex: (index) => {
      setSelectedOptionIndex(index);
      if (index !== -1) virtualizer.scrollToIndex(index, { align: 'auto' });
    },
    onSelectedOptionSubmit: submitIndex
  });

  const monogram = selected ? Array.from(selected.symbol.trim()).slice(0, 2).join('').toUpperCase() : '';

  return (
    <Combobox
      store={combobox}
      disabled={disabled}
      resetSelectionOnOptionHover={false}
      withinPortal
      width={288}
      position="bottom"
      offset={6}
      zIndex={APP_LAYERS.dialogPicker}
      middlewares={{ flip: true, shift: { padding: 12 } }}
      classNames={{
        dropdown: clsx(styles.dropdown, styles.assetDropdown),
        search: styles.assetSearch,
        option: styles.assetOption,
        empty: styles.dropdownEmpty
      }}>
      <Combobox.DropdownTarget>
        <div className={styles.selectorRow}>
          {leading}
          <Combobox.EventsTarget targetType="button" withExpandedAttribute>
            <button
              type="button"
              className={styles.assetPill}
              disabled={disabled}
              aria-label={selected ? `${t`Asset`}: ${selected.symbol}` : t`Select asset`}
              data-empty={!selected || undefined}
              data-autofocus={autoFocus || undefined}
              onClick={() => {
                if (opened) {
                  combobox.closeDropdown();
                } else {
                  combobox.openDropdown();
                }
              }}>
              {selected && (
                <span className={styles.assetMonogram} aria-hidden="true">
                  {monogram}
                </span>
              )}
              <span className={styles.ellipsis}>{selected ? selected.symbol : t`Select asset`}</span>
              <IconChevronDown size={14} stroke={1.75} className={styles.chevron} aria-hidden="true" />
            </button>
          </Combobox.EventsTarget>
        </div>
      </Combobox.DropdownTarget>

      <Combobox.Dropdown>
        <Combobox.Search
          value={search}
          onChange={(event) => {
            const nextValue = event.currentTarget.value;
            setSearch(nextValue);
            setSelectedOptionIndex(0);
          }}
          onKeyDown={(event) => {
            if (event.key === 'Escape') {
              event.stopPropagation();
              combobox.closeDropdown();
              combobox.focusTarget();
            }
          }}
          placeholder={t`Search symbol or name…`}
          aria-label={t`Asset`}
          leftSection={<IconSearch size={14} stroke={1.75} aria-hidden="true" />}
        />
        <Combobox.Options>
          {loading ? (
            <Combobox.Empty>
              <Trans>Loading…</Trans>
            </Combobox.Empty>
          ) : error ? (
            <Combobox.Empty>
              <div className={styles.dropdownError} role="alert">
                <span>
                  <Trans>Could not load assets.</Trans>
                </span>
                {onRetry && (
                  <Button type="button" size="xs" variant="default" onClick={onRetry}>
                    <Trans>Try again</Trans>
                  </Button>
                )}
              </div>
            </Combobox.Empty>
          ) : filtered.length === 0 ? (
            <Combobox.Empty>
              {side === 'Sell' && assets.length === 0 ? (
                <Trans>No holdings to sell in this portfolio</Trans>
              ) : (
                <Trans>No matches found</Trans>
              )}
            </Combobox.Empty>
          ) : (
            <ScrollArea.Autosize
              mah={224}
              type="scroll"
              scrollbarSize={4}
              viewportRef={setScrollParent}
              onMouseDown={(e) => e.preventDefault()}>
              <div style={{ height: virtualizer.getTotalSize(), position: 'relative' }}>
                {virtualizer.getVirtualItems().map((virtualItem) => {
                  const item = filtered[virtualItem.index];
                  if (!item) return null;
                  const formattedPrice =
                    item.lastPrice != null
                      ? format.currency(item.lastPrice, {
                          currency: item.currencyCode,
                          minimumFractionDigits: 2,
                          maximumFractionDigits: item.lastPrice < 1 ? 6 : 2
                        })
                      : undefined;
                  const formattedHeld =
                    item.heldQuantity != null ? format.number(item.heldQuantity, { maximumFractionDigits: 6 }) : undefined;
                  const metaText =
                    side === 'Sell' && formattedHeld != null
                      ? formattedPrice
                        ? `${formattedHeld} · ${formattedPrice}`
                        : formattedHeld
                      : (formattedPrice ?? formattedHeld);

                  return (
                    <Combobox.Option
                      key={item.id}
                      value={item.id}
                      active={item.id === selected?.id}
                      selected={virtualItem.index === selectedOptionIndex}
                      onClick={() => submitIndex(virtualItem.index)}
                      style={{
                        position: 'absolute',
                        top: 0,
                        left: 0,
                        width: '100%',
                        height: virtualItem.size,
                        transform: `translateY(${virtualItem.start}px)`
                      }}>
                      <span className={styles.assetOptionIdentity}>
                        <span className={styles.assetOptionSymbol}>{item.symbol}</span>
                        <span className={styles.assetOptionName}>
                          {item.name} · {item.marketCode}
                          {item.type === 'ETF' && <> · {t({ comment: 'Exchange-traded fund in the asset picker', message: 'ETF' })}</>}
                        </span>
                      </span>
                      {metaText && <span className={styles.assetOptionMeta}>{metaText}</span>}
                    </Combobox.Option>
                  );
                })}
              </div>
            </ScrollArea.Autosize>
          )}
        </Combobox.Options>
      </Combobox.Dropdown>
    </Combobox>
  );
}
