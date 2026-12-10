import { Trans, useLingui } from '@lingui/react/macro';
import { Combobox, ScrollArea, useCombobox } from '@mantine/core';
import { IconCheck, IconChevronDown } from '@tabler/icons-react';
import clsx from 'clsx';
import { useId } from 'react';
import { APP_LAYERS } from '~/theme/tokens';
import styles from './trade-modal.module.css';

export interface PortfolioItem {
  id: string;
  name: string;
}

export function PortfolioPickerRow({
  portfolios,
  selected,
  loading,
  error,
  onRetry,
  disabled,
  onSelect
}: {
  portfolios: PortfolioItem[];
  selected?: PortfolioItem;
  loading?: boolean;
  error?: boolean;
  onRetry?: () => void;
  disabled?: boolean;
  onSelect: (portfolioId: string) => void;
}) {
  const { t } = useLingui();
  const labelId = useId();
  const valueId = useId();
  const combobox = useCombobox({
    onDropdownClose: () => combobox.resetSelectedOption()
  });

  if (loading) {
    return (
      <div className={styles.metaRow}>
        <span className={styles.metaLabel}>
          <Trans>Portfolio</Trans>
        </span>
        <span className={clsx(styles.metaValue, styles.muted)}>
          <Trans>Loading…</Trans>
        </span>
      </div>
    );
  }

  if (error) {
    return (
      <div className={styles.metaRow}>
        <span className={styles.metaLabel}>
          <Trans>Portfolio</Trans>
        </span>
        <button type="button" className={styles.metaRetryButton} onClick={onRetry}>
          <Trans>Try again</Trans>
        </button>
      </div>
    );
  }

  if (portfolios.length <= 1) {
    return (
      <div className={styles.metaRow}>
        <span className={styles.metaLabel}>
          <Trans>Portfolio</Trans>
        </span>
        <span className={clsx(styles.metaValue, !selected && styles.muted)}>{selected ? selected.name : t`Create a portfolio first`}</span>
      </div>
    );
  }

  return (
    <Combobox
      store={combobox}
      disabled={disabled}
      withinPortal
      width={240}
      position="top"
      offset={6}
      zIndex={APP_LAYERS.dialogPicker}
      middlewares={{ flip: true, shift: { padding: 12 } }}
      classNames={{
        dropdown: clsx(styles.dropdown, styles.portfolioDropdown),
        option: styles.portfolioOption
      }}
      onOptionSubmit={(val) => {
        onSelect(val);
        combobox.closeDropdown();
      }}>
      <Combobox.DropdownTarget>
        <div className={styles.metaRow}>
          <span id={labelId} className={styles.metaLabel}>
            <Trans>Portfolio</Trans>
          </span>
          <Combobox.EventsTarget targetType="button" withExpandedAttribute>
            <button
              type="button"
              className={styles.metaButton}
              disabled={disabled}
              aria-labelledby={`${labelId} ${valueId}`}
              onClick={() => combobox.toggleDropdown()}>
              <span id={valueId} className={styles.ellipsis}>
                {selected?.name ?? t`Choose a portfolio`}
              </span>
              <IconChevronDown size={14} stroke={1.75} className={styles.chevron} aria-hidden="true" />
            </button>
          </Combobox.EventsTarget>
        </div>
      </Combobox.DropdownTarget>
      <Combobox.Dropdown>
        <Combobox.Options>
          <ScrollArea.Autosize mah={220} type="scroll" scrollbarSize={4}>
            {portfolios.map((portfolio) => (
              <Combobox.Option key={portfolio.id} value={portfolio.id} active={portfolio.id === selected?.id}>
                <span className={styles.ellipsis}>{portfolio.name}</span>
                {portfolio.id === selected?.id && <IconCheck size={14} stroke={2} aria-hidden="true" />}
              </Combobox.Option>
            ))}
          </ScrollArea.Autosize>
        </Combobox.Options>
      </Combobox.Dropdown>
    </Combobox>
  );
}
