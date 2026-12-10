import { Trans, useLingui } from '@lingui/react/macro';
import { Button, CloseButton, TextInput } from '@mantine/core';
import { IconSearch } from '@tabler/icons-react';
import clsx from 'clsx';
import { type ReactNode, useRef } from 'react';
import type { Position, PositionsModel } from '~/features/positions/hooks/use-positions-view';
import {
  getPositionCurrencyOptions,
  isDataStale,
  type PositionAllocation,
  type PositionHighlight
} from '~/features/positions/position-presentation';
import type { PositionOrder } from '~/features/positions/positions-page-data';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { LocalizedPagination } from '~/shared/components/localized-pagination';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from './position-cells.module.css';

export interface PositionAppearance {
  allocations?: ReadonlyMap<string, PositionAllocation>;
  highlight?: PositionHighlight;
}

export interface PositionRowsProps extends PositionAppearance {
  positions: Position[];
  select: (position: Position) => void;
  showPortfolio: boolean;
  market?: {
    weights: ReadonlyMap<string, number>;
    selectedId?: string;
    inlineDetails?: boolean;
    inspectorId?: string;
    order?: PositionOrder;
    onOrderChange?: (order: PositionOrder) => void;
  };
}

export function PositionsViewSearch({ model, autoFocus, className }: { model: PositionsModel; autoFocus?: boolean; className?: string }) {
  const { t } = useLingui();
  const input = useRef<HTMLInputElement>(null);

  return (
    <TextInput
      ref={input}
      className={className}
      aria-label={t`Search positions`}
      placeholder={t`Search positions`}
      leftSection={<IconSearch size={16} aria-hidden="true" />}
      rightSection={
        model.search && (
          <CloseButton
            size="sm"
            aria-label={t`Clear search`}
            onClick={() => {
              model.updateSearch('');
              input.current?.focus();
            }}
          />
        )
      }
      value={model.search}
      data-autofocus={autoFocus || undefined}
      onChange={(event) => model.updateSearch(event.currentTarget.value)}
    />
  );
}

export function PositionsState({
  model,
  children,
  market,
  hasActiveFilters,
  onClearFilters
}: {
  model: Pick<PositionsModel, 'query' | 'positions' | 'search'>;
  children: ReactNode;
  market?: boolean;
  hasActiveFilters?: boolean;
  onClearFilters?: () => void;
}) {
  const { t } = useLingui();
  if (model.query.isPending)
    return (
      <output className={styles.state}>
        <Trans>Loading positions…</Trans>
      </output>
    );
  if (model.query.isError) {
    return (
      <InlineState
        className={clsx(styles.state, styles.errorState)}
        error
        action={
          <Button variant="default" loading={model.query.isFetching} onClick={() => void model.query.refetch()}>
            <Trans>Try again</Trans>
          </Button>
        }>
        <Trans>Could not load positions.</Trans>
      </InlineState>
    );
  }
  if (!model.positions.length && market) {
    const filtered = hasActiveFilters ?? Boolean(model.search.trim());
    return (
      <div className={styles.marketEmpty}>
        <strong>{filtered ? <Trans>No positions found</Trans> : <Trans>No open positions.</Trans>}</strong>
        {filtered && (
          <InlineState
            action={
              onClearFilters && (
                <Button variant="default" size="xs" onClick={onClearFilters}>
                  <Trans>Clear</Trans>
                </Button>
              )
            }>
            <Trans>Try another search or choose a different portfolio.</Trans>
          </InlineState>
        )}
      </div>
    );
  }
  if (!model.positions.length)
    return (
      <InlineState className={styles.state}>{model.search.trim() ? t`No positions match this search.` : t`No open positions.`}</InlineState>
    );
  return children;
}

export function PositionPagination({ model }: { model: PositionsModel }) {
  const { t } = useLingui();
  if (model.pages <= 1) return null;
  return (
    <LocalizedPagination aria-label={t`Positions pages`} value={model.currentPage} total={model.pages} onChange={model.setPage} size="sm" />
  );
}

export function PositionQuantity({ position, compact, market }: { position: Position; compact?: boolean; market?: boolean }) {
  const format = useFormat();
  const quantity = format.number(position.quantity, { maximumFractionDigits: 20 });
  const average = format.currency(position.averageAcquisitionPrice, {
    ...getPositionCurrencyOptions(position.currencyCode, market),
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
  });
  if (compact)
    return (
      <small>
        <Trans>
          {quantity} units · {average}
        </Trans>
      </small>
    );
  return (
    <>
      <span className={clsx(styles.quantity, market && styles.truncate)} title={quantity}>
        {quantity}
      </span>
      <small className={styles.nowrap}>
        <Trans>Avg. {average}</Trans>
      </small>
    </>
  );
}

export function PositionPriceChange({ percentage, position }: { percentage: number; position: Position }) {
  const format = useFormat();
  const quotedAt = position.quote?.observedAt;
  const stale = isDataStale(quotedAt);
  const change = format.toLocalePercentage(percentage, 2, { signDisplay: 'exceptZero' });
  const tone = stale ? undefined : getFinanceTone(percentage);
  return (
    <FinanceBadge as="small" className={styles.stale} variant="text" tone={tone} data-stale={stale || undefined}>
      <Trans comment="Asset quote change versus the previous close, beneath the market price">Market move {change}</Trans>
    </FinanceBadge>
  );
}

export function PositionWeight({ weight, compact }: { weight: number; compact?: boolean }) {
  const format = useFormat();
  const percentage = format.toLocalePercentage(weight);
  return <small>{compact ? percentage : <Trans>{percentage} weight</Trans>}</small>;
}

export function PositionQuoteValue({ value, position, market }: { value?: number | null; position: Position; market?: boolean }) {
  const { t } = useLingui();
  const format = useFormat();
  if (value == null)
    return (
      <span className={styles.muted} role="img" aria-label={t`Unavailable`}>
        —
      </span>
    );
  const formatted = format.currency(value, {
    ...getPositionCurrencyOptions(position.currencyCode, market),
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
  });
  return (
    <span
      className={clsx(styles.stale, styles.truncate)}
      title={formatted}
      data-stale={isDataStale(position.quote?.observedAt) || undefined}>
      {formatted}
    </span>
  );
}

export function PositionReturn({ position, compact, market }: { position: Position; compact?: boolean; market?: boolean }) {
  const { t } = useLingui();
  const format = useFormat();
  const { unrealizedProfit: profit, unrealizedReturnPercentage: returnPercentage } = position;
  if (profit == null) {
    if (market) {
      return (
        <small>
          <Trans comment="Missing quote in the positions list">No price</Trans>
        </small>
      );
    }
    return (
      <small role="img" aria-label={t`Unavailable`}>
        —
      </small>
    );
  }
  const value = format.currency(profit, { ...getPositionCurrencyOptions(position.currencyCode, market), signDisplay: 'exceptZero' });
  const percentage = returnPercentage == null ? null : format.toLocalePercentage(returnPercentage, 2, { signDisplay: 'exceptZero' });
  const stale = isDataStale(position.quote?.observedAt);
  const tone = stale ? undefined : getFinanceTone(profit);
  if (compact)
    return (
      <FinanceBadge as="small" className={clsx(styles.return, styles.stale)} variant="text" tone={tone} data-stale={stale || undefined}>
        {percentage ?? value}
      </FinanceBadge>
    );
  return (
    <span className={styles.return}>
      <FinanceBadge
        className={clsx(styles.stale, styles.truncate)}
        variant="text"
        title={value}
        tone={tone}
        data-stale={stale || undefined}>
        {value}
      </FinanceBadge>
      {percentage && (
        <FinanceBadge as="small" className={clsx(styles.stale, styles.nowrap)} variant="text" tone={tone} data-stale={stale || undefined}>
          {percentage}
        </FinanceBadge>
      )}
    </span>
  );
}
