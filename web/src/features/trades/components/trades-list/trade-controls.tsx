import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Button, CloseButton, SegmentedControl, Select, TextInput } from '@mantine/core';
import { IconChevronLeft, IconChevronRight, IconSearch } from '@tabler/icons-react';
import { type ReactNode, useRef } from 'react';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { LocalizedPagination } from '~/shared/components/localized-pagination';
import { useFormat } from '~/shared/format/use-format';
import styles from './trades-list.module.css';
import type { TradesListModel } from './use-trades-list';

export function PortfolioTradeToolbar({ model, headingId }: { model: TradesListModel; headingId?: string }) {
  const { t } = useLingui();
  const count = model.filteredCount;

  return (
    <div className={styles.toolbar}>
      {headingId && (
        <div className={styles.toolbarTitle}>
          <h2 id={headingId}>
            <Trans>Trades</Trans>
          </h2>
          {model.result.isSuccess && (
            <output>
              <Plural value={count} one="# record" other="# records" />
            </output>
          )}
        </div>
      )}
      <fieldset className={styles.quickFilters} aria-label={t`Trade filters`}>
        <TradeSearch model={model} />
        <SegmentedControl
          className={styles.tradeType}
          aria-label={t`Trade type`}
          size="xs"
          withItemsBorders={false}
          value={model.filters.type ?? 'all'}
          data={[
            { label: t`All`, value: 'all' },
            { label: t`Purchase`, value: 'BUY' },
            { label: t`Sale`, value: 'SELL' }
          ]}
          onChange={(type) => model.update({ type: type === 'BUY' || type === 'SELL' ? type : null })}
        />
      </fieldset>
    </div>
  );
}

export function TradeSearch({ model, compact = true }: { model: TradesListModel; compact?: boolean }) {
  const { t } = useLingui();
  const input = useRef<HTMLInputElement>(null);
  const { filters, update } = model;

  return (
    <TextInput
      ref={input}
      className={compact ? styles.quickSearch : undefined}
      aria-label={t`Search trades`}
      placeholder={compact ? t`Search symbol…` : t`Search trades`}
      size={compact ? 'xs' : undefined}
      radius={compact ? 8 : 'sm'}
      leftSection={<IconSearch size={15} aria-hidden="true" />}
      rightSection={
        filters.query ? (
          <CloseButton
            size="sm"
            aria-label={t`Clear search`}
            onClick={() => {
              update({ query: '' });
              input.current?.focus();
            }}
          />
        ) : undefined
      }
      value={filters.query}
      onChange={(event) => update({ query: event.currentTarget.value })}
    />
  );
}

export function TradePageSize({ model, compact }: { model: TradesListModel; compact?: boolean }) {
  const { t } = useLingui();

  return (
    <Select
      aria-label={t`Trades per page`}
      className={compact ? styles.pageSize : styles.filterPageSize}
      size={compact ? 'xs' : undefined}
      allowDeselect={false}
      data={[10, 20, 50].map((size) => ({ value: String(size), label: t`${size} per page` }))}
      value={String(model.filters.pageSize)}
      onChange={(value) => {
        if (value) model.update({ pageSize: Number(value) });
      }}
    />
  );
}

export function PortfolioTradePagination({ model }: { model: TradesListModel }) {
  const { t } = useLingui();
  const format = useFormat();
  const { currentPage, pages, setPage, filteredCount, filters } = model;
  if (pages <= 1 && filteredCount <= 10 && filters.pageSize === 10) return null;

  return (
    <div className={styles.pagination}>
      <TradePageSize model={model} compact />
      {pages > 1 && (
        <nav className={styles.pageControls} aria-label={t`Trades pages`}>
          <ActionIcon
            variant="default"
            size={30}
            aria-label={t`Previous page`}
            disabled={currentPage <= 1}
            onClick={() => setPage(currentPage - 1)}>
            <IconChevronLeft size={15} aria-hidden="true" />
          </ActionIcon>
          <output>
            {format.number(currentPage)} / {format.number(pages)}
          </output>
          <ActionIcon
            variant="default"
            size={30}
            aria-label={t`Next page`}
            disabled={currentPage >= pages}
            onClick={() => setPage(currentPage + 1)}>
            <IconChevronRight size={15} aria-hidden="true" />
          </ActionIcon>
        </nav>
      )}
    </div>
  );
}

export function TradePagination({ model }: { model: TradesListModel }) {
  const { t } = useLingui();
  if (model.pages <= 1) return null;

  return (
    <LocalizedPagination aria-label={t`Trades pages`} value={model.currentPage} total={model.pages} onChange={model.setPage} size="sm" />
  );
}

export function TradeRowsState({ model, children }: { model: TradesListModel; children: ReactNode }) {
  const { t } = useLingui();
  if (model.result.isPending)
    return (
      <output className={styles.state}>
        <Trans>Loading trades…</Trans>
      </output>
    );
  if (model.result.isError) {
    return (
      <InlineState
        className={`${styles.state} ${styles.errorState}`}
        error
        action={
          <Button variant="default" loading={model.result.isFetching} onClick={() => void model.result.refetch()}>
            <Trans>Try again</Trans>
          </Button>
        }>
        <Trans>Could not load trades.</Trans>
      </InlineState>
    );
  }
  if (!model.visible.length)
    return <InlineState className={styles.state}>{model.activeCount ? t`No trades match these filters.` : t`No trades yet.`}</InlineState>;

  return children;
}
