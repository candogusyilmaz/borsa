import { Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import desktopStyles from './dashboard-summary.desktop.module.css';
import styles from './dashboard-summary.module.css';
import type { DashboardSummaryModel } from './use-dashboard-summary';

export function DashboardSummaryDesktop({ model }: { model: DashboardSummaryModel }) {
  const { t } = useLingui();
  const unavailable = (
    <span role="img" aria-label={t`Unavailable`}>
      —
    </span>
  );

  return (
    <dl className={clsx(styles.summary, desktopStyles.summary)} aria-label={t`Dashboard summary`}>
      <div className={styles.balance}>
        <dt>
          <span title={t`Value of your open investments`}>{model.balanceHeadline}</span>
          <span className={desktopStyles.balanceCurrency}>{model.reportingCurrency}</span>
        </dt>
        <dd className={clsx(styles.balanceValue, desktopStyles.balanceValue)}>{model.formattedBalance ?? unavailable}</dd>
        {model.hasOpenReturn && (
          <dd className={clsx(styles.balanceChange, desktopStyles.balanceChange)}>
            {model.formattedOpenReturnPercent != null && (
              <FinanceBadge className={styles.balanceBadge} tone={model.openReturnTone}>
                {model.formattedOpenReturnPercent}
              </FinanceBadge>
            )}
            <strong data-tone={model.openReturnTone}>{model.formattedOpenReturn ?? unavailable}</strong>
            {model.hasFxRate ? (
              <Trans comment="The gain or loss on open investments at the latest available exchange rates">
                Open positions · latest FX
              </Trans>
            ) : (
              <Trans comment="The gain or loss on investments the user still holds">On open positions</Trans>
            )}
          </dd>
        )}
        {model.partial && (
          <dd className={clsx(styles.balanceChange, desktopStyles.balanceChange)}>
            <Trans comment="Open positions covered by the displayed subtotal">
              {model.valuedPositionCount} of {model.openPositionCount} positions valued
            </Trans>
          </dd>
        )}
      </div>

      <div className={desktopStyles.daily}>
        <dt>
          <Trans comment="Change in the user's own investments during a verified market session">Daily change</Trans>
        </dt>
        {model.dailyChanges.length === 0 && <dd className={clsx(styles.metricValue, desktopStyles.metricValue)}>{unavailable}</dd>}
        {model.dailyChanges.map(({ currencyCode, tone, formattedChange, formattedPercent, sessionDate, formattedDate }) => (
          <dd key={currencyCode} className={clsx(styles.metricValue, desktopStyles.metricValue)}>
            <span data-tone={tone}>{formattedChange}</span>
            <small className={styles.metricDetail}>
              {formattedPercent != null && <span data-tone={tone}>{formattedPercent}</span>}
              {sessionDate && formattedDate && <time dateTime={sessionDate}>{formattedDate}</time>}
            </small>
          </dd>
        ))}
      </div>

      <div className={desktopStyles.realized}>
        <dt>
          <Trans comment="Profit or loss from investments the user has already sold">Realized gain/loss</Trans>
        </dt>
        {model.realizedEntries.length === 0 && (
          <dd className={clsx(styles.metricValue, desktopStyles.metricValue)}>{model.zeroRealized}</dd>
        )}
        {model.realizedEntries.map((entry) => (
          <dd key={entry.currencyCode} className={clsx(styles.metricValue, desktopStyles.metricValue)}>
            <span data-tone={entry.tone}>
              {model.showRealizedCurrencyCode && <small className={styles.amountCurrency}>{entry.currencyCode}</small>}
              {entry.formattedProfit ?? unavailable}
            </span>
            {entry.hasPartialCoverage && (
              <small className={styles.metricDetail}>
                <Trans comment="Coverage of realized sale results">
                  {entry.coveredSaleCount} of {entry.saleCount} sales covered
                </Trans>
              </small>
            )}
          </dd>
        ))}
        <dd>
          <button className={desktopStyles.periodSwitch} type="button" onClick={model.togglePeriod}>
            {model.periodAction}
          </button>
        </dd>
      </div>

      <div className={desktopStyles.wins}>
        <dt>
          <Trans comment="The share of recorded sales that made a profit">Win rate</Trans>
        </dt>
        <dd className={clsx(styles.metricValue, desktopStyles.metricValue)}>{model.winRate.formatted ?? unavailable}</dd>
        {model.winRate.formatted != null && (
          <dd className={styles.metricDetail}>
            <Trans comment="Number of profitable sales out of the total number of recorded sales">
              {model.winRate.profitableSaleCount} / {model.winRate.saleCount} profitable sales
            </Trans>
          </dd>
        )}
        {model.winRate.hasPartialCoverage && (
          <dd className={styles.metricDetail}>
            <Trans comment="How many sales have a known profit or loss">
              {model.winRate.coveredSaleCount} of {model.winRate.saleCount} sales covered
            </Trans>
          </dd>
        )}
      </div>
    </dl>
  );
}
