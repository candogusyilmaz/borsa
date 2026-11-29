import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { VisuallyHidden } from '@mantine/core';
import { useState } from 'react';
import type { components } from '~/api/schema';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import styles from '../pages/dashboard-page.module.css';

export function DashboardSummary({ dashboard, isMobile }: { dashboard: components['schemas']['DashboardView']; isMobile: boolean }) {
  const { t } = useLingui();
  const format = useFormat();
  const [thisMonth, setThisMonth] = useState(false);
  const { reportingCurrency, valuation, profitByCurrency, sales } = dashboard;
  const partial = valuation.valuedPositionCount < valuation.openPositionCount;
  const dailyChanges = profitByCurrency.flatMap(({ currencyCode, sessionPnl }) =>
    sessionPnl?.sessionProfit == null ? [] : [{ currencyCode, change: sessionPnl.sessionProfit, sessionPnl }]
  );
  const unavailable = (
    <span role="img" aria-label={t`Unavailable`}>
      —
    </span>
  );
  const signed = (amount: number | null | undefined, currency: string) =>
    amount == null ? unavailable : format.currency(amount, { currency, signDisplay: 'exceptZero' });
  const signedPercent = (percentage: number) => format.toLocalePercentage(percentage, 2, { signDisplay: 'exceptZero' });
  const periodAction = thisMonth
    ? t({ comment: 'Toggle from this month’s realized result to all time', message: 'This month · see all time' })
    : t({ comment: 'Toggle from the all-time realized result to this month', message: 'All time · see this month' });
  const hasOpenReturn = !partial && valuation.unrealizedProfit != null && valuation.openPositionCount > 0;
  const showInlineDaily = isMobile && dailyChanges.length > 0;

  return (
    <dl className={styles.summary} aria-label={t`Dashboard summary`}>
      <div className={styles.balance}>
        <dt>
          <span title={t`Value of your open investments`}>
            {partial
              ? t`Priced subtotal`
              : t({ comment: 'Dashboard headline for the total value of open investments', message: 'Total balance' })}
          </span>
          <span className={styles.balanceCurrency}>{reportingCurrency}</span>
        </dt>
        <dd className={styles.balanceValue}>
          {valuation.pricedMarketValue == null ? unavailable : format.toCurrency(valuation.pricedMarketValue, false, reportingCurrency)}
        </dd>
        {(showInlineDaily || hasOpenReturn) && (
          <dd className={styles.balanceChange}>
            {hasOpenReturn && valuation.unrealizedReturnPercentage != null && (
              <FinanceBadge className={styles.balanceBadge} tone={getFinanceTone(valuation.unrealizedProfit ?? undefined)}>
                {signedPercent(valuation.unrealizedReturnPercentage)}
              </FinanceBadge>
            )}
            {showInlineDaily ? (
              <>
                <VisuallyHidden>
                  <Trans>Daily change</Trans>
                </VisuallyHidden>
                {dailyChanges.map(({ currencyCode, change, sessionPnl }) => (
                  <span key={currencyCode} className={styles.inlineDaily}>
                    <strong data-tone={getFinanceTone(change)}>
                      {signed(change, currencyCode)}
                      {sessionPnl.capitalCommittedReturnPercentage != null &&
                        ` (${signedPercent(sessionPnl.capitalCommittedReturnPercentage)})`}
                    </strong>
                    {sessionPnl.window?.sessionDate && (
                      <time dateTime={sessionPnl.window.sessionDate}>
                        {format.date(new Date(sessionPnl.window.sessionDate), { day: 'numeric', month: 'short', timeZone: 'UTC' })}
                      </time>
                    )}
                  </span>
                ))}
              </>
            ) : (
              <>
                <strong data-tone={getFinanceTone(valuation.unrealizedProfit ?? undefined)}>
                  {signed(valuation.unrealizedProfit, reportingCurrency)}
                </strong>
                {valuation.oldestFxRateAt ? (
                  <Trans comment="The gain or loss on open investments at the latest available exchange rates">
                    Open positions · latest FX
                  </Trans>
                ) : (
                  <Trans comment="The gain or loss on investments the user still holds">On open positions</Trans>
                )}
              </>
            )}
          </dd>
        )}
        {partial && (
          <dd className={styles.balanceChange}>
            <Trans comment="Open positions covered by the displayed subtotal">
              {valuation.valuedPositionCount} of {valuation.openPositionCount} positions valued
            </Trans>
          </dd>
        )}
      </div>

      {!isMobile && (
        <div className={styles.daily}>
          <dt>
            <Trans comment="Change in the user's own investments during a verified market session">Daily change</Trans>
          </dt>
          {dailyChanges.length === 0 && <dd className={styles.metricValue}>{unavailable}</dd>}
          {dailyChanges.map(({ currencyCode, change, sessionPnl }) => (
            <dd key={currencyCode} className={styles.metricValue}>
              <span data-tone={getFinanceTone(change)}>{signed(change, currencyCode)}</span>
              <small className={styles.metricDetail}>
                {sessionPnl.capitalCommittedReturnPercentage != null && (
                  <span data-tone={getFinanceTone(change)}>{signedPercent(sessionPnl.capitalCommittedReturnPercentage)}</span>
                )}
                {sessionPnl.window?.sessionDate && (
                  <time dateTime={sessionPnl.window.sessionDate}>
                    {format.date(new Date(sessionPnl.window.sessionDate), { day: 'numeric', month: 'short', timeZone: 'UTC' })}
                  </time>
                )}
              </small>
            </dd>
          ))}
        </div>
      )}

      <div className={styles.realized}>
        <dt>
          {isMobile ? (
            <button className={styles.realizedToggle} type="button" title={periodAction} onClick={() => setThisMonth(!thisMonth)}>
              {thisMonth ? (
                <Trans comment="Mobile metric for gains or losses on investments sold this month">Realized (This month)</Trans>
              ) : (
                <Trans comment="Mobile metric for gains or losses on all investments sold">Realized (All time)</Trans>
              )}
            </button>
          ) : (
            <Trans comment="Profit or loss from investments the user has already sold">Realized gain/loss</Trans>
          )}
        </dt>
        {profitByCurrency.length === 0 && <dd className={styles.metricValue}>{format.toCurrency(0, false, reportingCurrency)}</dd>}
        {profitByCurrency.map(({ currencyCode, lifetimeRealized, currentMonthRealized }) => {
          const amount = thisMonth ? currentMonthRealized : lifetimeRealized;
          return (
            <dd key={currencyCode} className={styles.metricValue}>
              <span data-tone={getFinanceTone(amount.profit)}>
                {profitByCurrency.length > 1 && <small className={styles.amountCurrency}>{currencyCode}</small>}
                {signed(amount.profit, currencyCode)}
              </span>
              {amount.coveredSaleCount !== amount.saleCount && (
                <small className={styles.metricDetail}>
                  <Trans comment="Coverage of realized sale results">
                    {amount.coveredSaleCount} of {amount.saleCount} sales covered
                  </Trans>
                </small>
              )}
            </dd>
          );
        })}
        {!isMobile && (
          <dd>
            <button className={styles.periodSwitch} type="button" onClick={() => setThisMonth(!thisMonth)}>
              {periodAction}
            </button>
          </dd>
        )}
      </div>

      <div className={styles.wins}>
        <dt>
          <Trans comment="The share of recorded sales that made a profit">Win rate</Trans>
        </dt>
        <dd className={isMobile ? `${styles.metricValue} ${styles.inlineWin}` : styles.metricValue}>
          {sales.winRatePercentage == null ? unavailable : format.toLocalePercentage(sales.winRatePercentage, 2)}
          {isMobile && sales.winRatePercentage != null && (
            <small className={styles.metricDetail}>
              <Plural value={sales.saleCount} one="(# sale)" other="(# sales)" comment="Number of sales used for the dashboard win rate" />
            </small>
          )}
        </dd>
        {!isMobile && sales.winRatePercentage != null && (
          <dd className={styles.metricDetail}>
            <Trans comment="Number of profitable sales out of the total number of recorded sales">
              {sales.profitableSaleCount} / {sales.saleCount} profitable sales
            </Trans>
          </dd>
        )}
        {sales.coveredSaleCount !== sales.saleCount && (
          <dd className={styles.metricDetail}>
            <Trans comment="How many sales have a known profit or loss">
              {sales.coveredSaleCount} of {sales.saleCount} sales covered
            </Trans>
          </dd>
        )}
      </div>
    </dl>
  );
}
