import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, Select, VisuallyHidden } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconFilter } from '@tabler/icons-react';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { useLockedIsMobile } from '~/shared/hooks/use-is-mobile';
import { TradePageSize, TradeSearch } from './trade-controls';
import styles from './trades-list.module.css';
import type { TradesListModel } from './use-trades-list';

export function TradeFiltersBar({ model }: { model: TradesListModel }) {
  const [opened, filter] = useDisclosure();
  const isMobile = useLockedIsMobile(opened);

  return isMobile ? <TradeFiltersMobile model={model} opened={opened} filter={filter} /> : <TradeFilterFields model={model} />;
}

function TradeFiltersMobile({
  model,
  opened,
  filter
}: {
  model: TradesListModel;
  opened: boolean;
  filter: { open: () => void; close: () => void };
}) {
  const { t } = useLingui();

  return (
    <>
      <Button
        className={styles.filterButton}
        variant="default"
        onClick={filter.open}
        leftSection={<IconFilter size={16} aria-hidden="true" />}
        aria-haspopup="dialog"
        aria-expanded={opened}>
        <Trans>Filter</Trans>
        {model.activeCount > 0 && (
          <>
            <span className={styles.filterCount} aria-hidden="true">
              {model.activeCount}
            </span>
            <VisuallyHidden>
              {' '}
              <Plural value={model.activeCount} one="(# active filter)" other="(# active filters)" />
            </VisuallyHidden>
          </>
        )}
      </Button>
      <ResponsiveOverlay opened={opened} onClose={filter.close} title={t`Filter trades`}>
        <TradeFilterFields model={model} />
        <Button mt="md" fullWidth onClick={filter.close}>
          <Plural value={model.filteredCount} one="Show # trade" other="Show # trades" />
        </Button>
      </ResponsiveOverlay>
    </>
  );
}

function TradeFilterFields({ model }: { model: TradesListModel }) {
  const { t } = useLingui();
  const { filters, update, portfolioOptions, activeCount, reset } = model;
  const types = [
    { label: t({ comment: 'Button or filter for a purchase of an asset', message: 'Buy' }), value: 'BUY' },
    { label: t({ comment: 'Button or filter for a sale of an asset', message: 'Sell' }), value: 'SELL' }
  ];
  const setType = (type: string | null) => update({ type: type === 'BUY' || type === 'SELL' ? type : null });

  return (
    <fieldset className={styles.filters} aria-label={t`Trade filters`}>
      <TradeSearch model={model} compact={false} />
      {portfolioOptions.length > 1 && (
        <Select
          aria-label={t`Portfolio`}
          placeholder={t`All portfolios`}
          data={portfolioOptions}
          value={filters.portfolio}
          onChange={(portfolio) => update({ portfolio })}
          clearable
          clearButtonProps={{ 'aria-label': t`Clear selection` }}
        />
      )}
      <Select
        aria-label={t`Trade type`}
        placeholder={t`All types`}
        data={types}
        value={filters.type}
        onChange={setType}
        clearable
        clearButtonProps={{ 'aria-label': t`Clear selection` }}
      />
      <TradePageSize model={model} />
      {activeCount > 0 && (
        <Button variant="subtle" onClick={reset}>
          <Trans comment="Reset the currently applied trade filters">Clear</Trans>
        </Button>
      )}
    </fieldset>
  );
}
