import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, Skeleton, Tooltip } from '@mantine/core';
import { useState } from 'react';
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
  query: { data?: PortfolioReport; isPending: boolean; isError: boolean; refetch: () => unknown };
  positions: Position[];
  onOpenPosition?: (position: Position) => void;
  highlight?: PositionHighlight;
}

export function PortfolioOverview({ query, positions, onOpenPosition, highlight }: OverviewProps) {
  const { t } = useLingui();
  const format = useFormat();
  if (query.isPending) return <Skeleton h={140} aria-label={t`Loading portfolio overview`} />;
  if (query.isError) {
    return (
      <InlineState
        className={styles.state}
        error
        action={
          <Button variant="default" onClick={() => void query.refetch()}>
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
      {report.valuations.map((valuation) => (
        <div className={styles.currency} key={valuation.currencyCode}>
          <Balance
            valuation={valuation}
            profit={report.profitByCurrency.find(({ currencyCode }) => currencyCode === valuation.currencyCode)}
          />
          {onOpenPosition && (
            <Allocation valuation={valuation} positions={positions} onOpenPosition={onOpenPosition} highlight={highlight} />
          )}
        </div>
      ))}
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
  const money = (amount: number | null | undefined, signed = false) =>
    amount == null ? '—' : format.currency(amount, { currency: currencyCode, signDisplay: signed ? 'exceptZero' : undefined });
  return (
    <div className={styles.balance}>
      <dl>
        <div>
          <dt>
            {partial ? t`Priced subtotal` : t`Invested asset value`} · {currencyCode}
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
          <dd>{money(profit?.lifetimeRealized.profit, true)}</dd>
        </div>
        {profit && profit.lifetimeRealized.coveredSaleCount !== profit.lifetimeRealized.saleCount && (
          <div className={styles.cost}>
            <Trans comment="Sale projection coverage">
              {profit.lifetimeRealized.coveredSaleCount} of {profit.lifetimeRealized.saleCount} sales covered
            </Trans>
          </div>
        )}
        <div className={styles.cost}>
          <dt>
            <Trans>Lifetime investment P&L</Trans>
          </dt>
          <dd>{money(profit?.lifetimeInvestmentProfit, true)}</dd>
        </div>
        <div className={styles.cost}>
          <dt>
            <Trans comment="Personal investment result during a verified market session">Session P&L</Trans>
          </dt>
          <dd>{profit?.sessionPnl?.sessionProfit == null ? <Trans>Unavailable</Trans> : money(profit.sessionPnl.sessionProfit, true)}</dd>
        </div>
      </dl>
      {partial && (
        <p className={styles.state}>
          <Trans comment="Valuation coverage, priced positions out of all open positions">
            {valuedPositionCount} of {openPositionCount} positions valued
          </Trans>
        </p>
      )}
      {oldestQuoteAt && (
        <p className={styles.state}>
          <Trans>Oldest included quote · {format.toShortDateTime(new Date(oldestQuoteAt))}</Trans>
        </p>
      )}
    </div>
  );
}

export function PortfolioAllocation({
  valuations,
  positions,
  onOpenPosition,
  highlight
}: {
  valuations: Valuation[];
  positions: Position[];
  onOpenPosition: (position: Position) => void;
  highlight: PositionHighlight;
}) {
  return (
    <div className={styles.allocationGroup}>
      {valuations
        .filter(({ allocation }) => allocation.length > 0)
        .map((valuation) => (
          <Allocation
            key={valuation.currencyCode}
            valuation={valuation}
            positions={positions}
            onOpenPosition={onOpenPosition}
            highlight={highlight}
          />
        ))}
    </div>
  );
}

function Allocation({
  valuation,
  positions,
  onOpenPosition,
  highlight
}: {
  valuation: Valuation;
  positions: Position[];
  onOpenPosition: (position: Position) => void;
  highlight?: PositionHighlight;
}) {
  const { t } = useLingui();
  const format = useFormat();
  const [expanded, setExpanded] = useState(false);
  const currency = valuation.currencyCode;
  const byId = new Map(positions.map((position) => [position.id, position]));
  const entries = valuation.allocation.flatMap(({ positionId, weightPercentage }, index) => {
    const position = byId.get(positionId);
    if (!position || position.marketValue == null) return [];
    return [
      {
        position,
        weightPercentage,
        returnPercentage: position.unrealizedReturnPercentage,
        colorIndex: index % 6,
        weight: format.toLocalePercentage(weightPercentage, 1),
        money: format.toCurrency(position.marketValue, false, currency)
      }
    ];
  });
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
      <ul className={styles.legend}>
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
        <Button variant="subtle" size="compact-sm" aria-expanded={expanded} onClick={() => setExpanded((value) => !value)}>
          {expanded ? <Trans>Show fewer assets</Trans> : <Trans>Show all assets</Trans>}
        </Button>
      )}
    </div>
  );
}
