import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, Select } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconFilter } from '@tabler/icons-react';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { TradePageSize, TradeSearch } from './trade-controls';
import styles from './trades-list.module.css';
import type { TradesListModel } from './use-trades-list';

export function TradeFiltersBar({ model }: { model: TradesListModel }) {
  const isMobile = useIsMobile();

  return isMobile ? <TradeFiltersMobile model={model} /> : <TradeFilterFields model={model} />;
}

function TradeFiltersMobile({ model }: { model: TradesListModel }) {
  const { t } = useLingui();
  const [opened, filter] = useDisclosure();

  return (
    <>
      <Button
        className={styles.filterButton}
        variant="default"
        onClick={filter.open}
        leftSection={<IconFilter size={16} />}
        aria-haspopup="dialog">
        <Trans>Filter</Trans> {model.activeCount > 0 && <span className={styles.filterCount}>{model.activeCount}</span>}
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
      <Select
        aria-label={t`Portfolio`}
        placeholder={t`All portfolios`}
        data={portfolioOptions}
        value={filters.portfolio}
        onChange={(portfolio) => update({ portfolio })}
        clearable
        clearButtonProps={{ 'aria-label': t`Clear selection` }}
      />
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
