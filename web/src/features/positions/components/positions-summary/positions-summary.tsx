import { Plural, Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import type { components } from '~/api/schema';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from './positions-summary.module.css';

interface PositionsSummaryProps {
  valuations: components['schemas']['Valuation'][];
  ready: boolean;
  headingAs: 'h1' | 'div';
  className?: string;
}

export function PositionsSummary({ valuations, ready, headingAs, className }: PositionsSummaryProps) {
  const { t } = useLingui();
  const format = useFormat();
  const unavailable = (
    <span role="img" aria-label={t`Unavailable`}>
      —
    </span>
  );

  return (
    <div className={clsx(styles.summary, className)}>
      {headingAs === 'div' ? (
        <div className={styles.eyebrow}>
          <Trans>Invested asset value</Trans>
        </div>
      ) : (
        <h1 className={styles.eyebrow}>
          <Trans>Open positions</Trans>
        </h1>
      )}
      {!valuations.length && (
        <div className={styles.valueLine}>
          <strong className={styles.value}>{ready ? format.number(0) : unavailable}</strong>
        </div>
      )}
      {valuations.map(
        ({
          currencyCode,
          pricedMarketValue,
          remainingCostBasis,
          unrealizedProfit,
          unrealizedReturnPercentage,
          openPositionCount,
          valuedPositionCount
        }) => {
          const partial = valuedPositionCount < openPositionCount;
          const gain =
            unrealizedProfit == null ? null : format.currency(unrealizedProfit, { currency: currencyCode, signDisplay: 'exceptZero' });
          const percent =
            unrealizedReturnPercentage == null
              ? null
              : format.toLocalePercentage(unrealizedReturnPercentage, 2, { signDisplay: 'exceptZero' });
          return (
            <div key={currencyCode} className={styles.balance}>
              <div className={styles.valueLine}>
                <span className={styles.currency}>{currencyCode}</span>
                <strong className={styles.value}>
                  {pricedMarketValue == null ? unavailable : format.toCurrency(pricedMarketValue, false, currencyCode)}
                </strong>
                {gain != null && (
                  <FinanceBadge className={styles.badge} tone={getFinanceTone(unrealizedProfit)}>
                    <Trans comment="Unrealized money gain beside the total invested asset value">Unrealized P&L</Trans> {gain}
                    {percent && <> ({percent})</>}
                  </FinanceBadge>
                )}
              </div>
              <div className={styles.summaryMeta}>
                <span>
                  {partial ? (
                    <Trans comment="Valuation coverage, priced positions out of all open positions">
                      Priced subtotal · {valuedPositionCount} of {openPositionCount} positions
                    </Trans>
                  ) : (
                    <Plural value={openPositionCount} one="# open position" other="# open positions" />
                  )}
                </span>
                {remainingCostBasis != null && (
                  <span>
                    <Trans>{format.toCurrency(remainingCostBasis, false, currencyCode)} remaining cost basis</Trans>
                  </span>
                )}
              </div>
            </div>
          );
        }
      )}
    </div>
  );
}
