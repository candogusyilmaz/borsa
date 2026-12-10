import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, Skeleton, Tooltip } from '@mantine/core';
import { useId, useState } from 'react';
import type { components } from '~/api/schema';
import type { Position } from '~/features/positions/hooks/use-positions-view';
import { getPositionHighlightProps, type PositionHighlight } from '~/features/positions/position-presentation';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from './portfolio-overview.module.css';

type Valuation = components['schemas']['Valuation'];
type NativeProfit = components['schemas']['NativeProfit'];
type PortfolioReport = components['schemas']['PortfolioReport'];

interface OverviewProps {
  query: { data?: PortfolioReport; isPending: boolean; isError: boolean; isFetching?: boolean; refetch: () => unknown };
  positions: Position[];
  onOpenPosition?: (position: Position) => void;
  highlight?: PositionHighlight;
  expandedAllocations?: Record<string, boolean>;
  onToggleAllocationExpanded?: (currencyCode: string) => void;
}

function getAllocationEntries(valuation: Valuation, positions: Position[]) {
  const byId = new Map(positions.map((position) => [position.id, position]));
  return valuation.allocation.flatMap(({ positionId, weightPercentage }, index) => {
    const position = byId.get(positionId);
    if (!position || position.marketValue == null) return [];
    return [{ position, weightPercentage, colorIndex: index % 6 }];
  });
}

export function PortfolioOverview({
  query,
  positions,
  onOpenPosition,
  highlight,
  expandedAllocations,
  onToggleAllocationExpanded
}: OverviewProps) {
  const { t } = useLingui();
  const format = useFormat();
  if (query.isPending) {
    return (
      <output className={styles.loadingState} aria-label={t`Loading portfolio overview`}>
        <Skeleton h={140} />
      </output>
    );
  }
  if (query.isError) {
    return (
      <InlineState
        className={styles.state}
        error
        action={
          <Button variant="default" loading={query.isFetching} onClick={() => void query.refetch()}>
            <Trans>Try again</Trans>
          </Button>
        }>
        <Trans>Could not load the portfolio overview.</Trans>
      </InlineState>
    );
  }
  const report = query.data;
  if (!report?.valuations.length) {
    return (
      <InlineState className={styles.state}>
        <Trans>Invested asset value</Trans> · {format.number(0)}
      </InlineState>
    );
  }

  return (
    <section className={styles.hero} aria-label={t`Portfolio valuation`}>
      {report.valuations.map((valuation) => {
        const hasAllocation = Boolean(onOpenPosition && getAllocationEntries(valuation, positions).length > 0);
        return (
          <div className={styles.currency} data-single={!hasAllocation || undefined} key={valuation.currencyCode}>
            <Balance
              valuation={valuation}
              profit={report.profitByCurrency.find(({ currencyCode }) => currencyCode === valuation.currencyCode)}
            />
            {hasAllocation && onOpenPosition && (
              <Allocation
                valuation={valuation}
                positions={positions}
                onOpenPosition={onOpenPosition}
                highlight={highlight}
                expanded={expandedAllocations?.[valuation.currencyCode]}
                onToggleExpanded={onToggleAllocationExpanded ? () => onToggleAllocationExpanded(valuation.currencyCode) : undefined}
              />
            )}
          </div>
        );
      })}
    </section>
  );
}

function Balance({ valuation, profit }: { valuation: Valuation; profit?: NativeProfit }) {
  const { t } = useLingui();
  const format = useFormat();
  const {
    currencyCode,
    pricedMarketValue,
    remainingCostBasis,
    unrealizedProfit,
    unrealizedReturnPercentage,
    openPositionCount,
    valuedPositionCount,
    oldestQuoteAt
  } = valuation;
  const partial = valuedPositionCount < openPositionCount;
  const showPricedSubtotal = partial && valuedPositionCount > 0;
  const unavailable = (
    <span role="img" aria-label={t`Unavailable`}>
      —
    </span>
  );
  const money = (amount: number | null | undefined, signed = false) =>
    amount == null ? unavailable : format.currency(amount, { currency: currencyCode, signDisplay: signed ? 'exceptZero' : undefined });
  const hasPartialRealized = profit != null && profit.lifetimeRealized.coveredSaleCount !== profit.lifetimeRealized.saleCount;

  return (
    <div className={styles.balance}>
      <dl>
        <div>
          <dt>
            {showPricedSubtotal ? t`Priced subtotal` : t`Invested asset value`} · {currencyCode}
          </dt>
          <dd className={styles.balanceValue}>{money(pricedMarketValue)}</dd>
        </div>
        <div className={styles.return}>
          <dt>
            <Trans>Unrealized P&L</Trans>
          </dt>
          <dd>
            {unrealizedReturnPercentage != null && (
              <FinanceBadge tone={getFinanceTone(unrealizedProfit)}>
                {format.toLocalePercentage(unrealizedReturnPercentage, 2, { signDisplay: 'exceptZero' })}
              </FinanceBadge>
            )}
            <FinanceBadge variant="text" tone={getFinanceTone(unrealizedProfit)}>
              {money(unrealizedProfit, true)}
            </FinanceBadge>
          </dd>
        </div>
        <div className={styles.cost}>
          <dt>
            <Trans>Remaining cost basis</Trans>
          </dt>
          <dd>{money(remainingCostBasis)}</dd>
        </div>
        <div className={styles.cost}>
          <dt>
            <Trans>Lifetime realized P&L</Trans>
          </dt>
          <dd>
            <FinanceBadge variant="text" tone={getFinanceTone(profit?.lifetimeRealized.profit)}>
              {money(profit?.lifetimeRealized.profit, true)}
            </FinanceBadge>
          </dd>
        </div>
        <div className={styles.cost}>
          <dt>
            <Trans>Lifetime investment P&L</Trans>
          </dt>
          <dd>
            <FinanceBadge variant="text" tone={getFinanceTone(profit?.lifetimeInvestmentProfit)}>
              {money(profit?.lifetimeInvestmentProfit, true)}
            </FinanceBadge>
          </dd>
        </div>
        <div className={styles.cost}>
          <dt>
            <Trans comment="Personal investment result during a verified market session">Session P&L</Trans>
          </dt>
          <dd>
            {profit?.sessionPnl?.sessionProfit == null ? (
              unavailable
            ) : (
              <FinanceBadge variant="text" tone={getFinanceTone(profit.sessionPnl.sessionProfit)}>
                {money(profit.sessionPnl.sessionProfit, true)}
              </FinanceBadge>
            )}
          </dd>
        </div>
      </dl>
      {hasPartialRealized && profit && (
        <p className={styles.state}>
          <Trans comment="Sale projection coverage">
            {profit.lifetimeRealized.coveredSaleCount} of {profit.lifetimeRealized.saleCount} sales covered
          </Trans>
        </p>
      )}
      {partial && (
        <p className={styles.state}>
          <Trans comment="Valuation coverage, priced positions out of all open positions">
            {valuedPositionCount} of {openPositionCount} positions valued
          </Trans>
        </p>
      )}
      {oldestQuoteAt && (
        <p className={styles.state}>
          <Trans>
            Oldest included quote · <time dateTime={oldestQuoteAt}>{format.toShortDateTime(new Date(oldestQuoteAt))}</time>
          </Trans>
        </p>
      )}
    </div>
  );
}

export function PortfolioAllocation({
  valuations,
  positions,
  onOpenPosition,
  highlight,
  expandedAllocations,
  onToggleAllocationExpanded
}: {
  valuations: Valuation[];
  positions: Position[];
  onOpenPosition: (position: Position) => void;
  highlight: PositionHighlight;
  expandedAllocations?: Record<string, boolean>;
  onToggleAllocationExpanded?: (currencyCode: string) => void;
}) {
  const populated = valuations.filter((valuation) => getAllocationEntries(valuation, positions).length > 0);
  if (populated.length === 0) return null;

  return (
    <div className={styles.allocationGroup}>
      {populated.map((valuation) => (
        <Allocation
          key={valuation.currencyCode}
          valuation={valuation}
          positions={positions}
          onOpenPosition={onOpenPosition}
          highlight={highlight}
          expanded={expandedAllocations?.[valuation.currencyCode]}
          onToggleExpanded={onToggleAllocationExpanded ? () => onToggleAllocationExpanded(valuation.currencyCode) : undefined}
        />
      ))}
    </div>
  );
}

function Allocation({
  valuation,
  positions,
  onOpenPosition,
  highlight,
  expanded: controlledExpanded,
  onToggleExpanded
}: {
  valuation: Valuation;
  positions: Position[];
  onOpenPosition: (position: Position) => void;
  highlight?: PositionHighlight;
  expanded?: boolean;
  onToggleExpanded?: () => void;
}) {
  const { t } = useLingui();
  const format = useFormat();
  const legendId = useId();
  const [localExpanded, setLocalExpanded] = useState(false);
  const expanded = controlledExpanded ?? localExpanded;
  const toggleExpanded = onToggleExpanded ?? (() => setLocalExpanded((value) => !value));
  const currency = valuation.currencyCode;
  const rawEntries = getAllocationEntries(valuation, positions);
  const entries = rawEntries.map(({ position, weightPercentage, colorIndex }) => ({
    position,
    weightPercentage,
    returnPercentage: position.unrealizedReturnPercentage,
    colorIndex,
    weight: format.toLocalePercentage(weightPercentage, 1),
    money: format.toCurrency(position.marketValue!, false, currency)
  }));
  if (!entries.length) return null;

  return (
    <div className={styles.allocation} data-has-highlight={entries.some(({ position }) => position.id === highlight?.id) || undefined}>
      <div className={styles.allocationHeading}>
        <h2>
          <Trans>Asset allocation</Trans>
        </h2>
        <span>
          <Plural value={entries.length} one="# position" other="# positions" /> · {currency}
        </span>
      </div>
      <fieldset className={styles.allocationBar} aria-label={t`${currency} allocation by quoted value`}>
        {entries.map(({ position, weightPercentage, colorIndex, weight, money }) => {
          const label = `${position.asset.symbol} · ${weight} · ${money}`;
          return (
            <Tooltip key={position.id} label={label} events={{ hover: true, focus: true, touch: false }}>
              <button
                type="button"
                style={{ flexGrow: weightPercentage }}
                data-asset-color={colorIndex}
                aria-label={label}
                aria-haspopup="dialog"
                onClick={() => onOpenPosition(position)}
                {...getPositionHighlightProps(position.id, highlight)}
              />
            </Tooltip>
          );
        })}
      </fieldset>
      <ul id={legendId} className={styles.legend}>
        {(expanded ? entries : entries.slice(0, 4)).map(({ position, colorIndex, weight, money, returnPercentage }) => (
          <li key={position.id}>
            <button
              type="button"
              data-asset-color={colorIndex}
              aria-haspopup="dialog"
              onClick={() => onOpenPosition(position)}
              {...getPositionHighlightProps(position.id, highlight)}>
              <span className={styles.legendIdentity}>
                <span className={styles.dot} aria-hidden="true" />
                <strong>{position.asset.symbol}</strong>
                <small>{weight}</small>
              </span>
              <span className={styles.legendValue}>
                {money}
                {returnPercentage != null && (
                  <FinanceBadge as="small" variant="text" tone={getFinanceTone(returnPercentage)}>
                    {format.toLocalePercentage(returnPercentage, 2, { signDisplay: 'exceptZero' })}
                  </FinanceBadge>
                )}
              </span>
            </button>
          </li>
        ))}
      </ul>
      {entries.length > 4 && (
        <Button
          className={styles.expandButton}
          variant="subtle"
          size="compact-sm"
          aria-expanded={expanded}
          aria-controls={legendId}
          onClick={toggleExpanded}>
          {expanded ? <Trans>Show fewer assets</Trans> : <Trans>Show all assets</Trans>}
        </Button>
      )}
    </div>
  );
}
