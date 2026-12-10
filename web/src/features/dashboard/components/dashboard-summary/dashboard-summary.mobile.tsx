import { Plural, Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import mobileStyles from './dashboard-summary.mobile.module.css';
import styles from './dashboard-summary.module.css';
import type { DashboardSummaryModel } from './use-dashboard-summary';

export function DashboardSummaryMobile({ model }: { model: DashboardSummaryModel }) {
  const { t } = useLingui();
  const showInlineDaily = model.dailyChanges.length > 0;
  const unavailable = (
    <span role="img" aria-label={t`Unavailable`}>
      —
    </span>
  );

  return (
    <dl className={clsx(styles.summary, mobileStyles.summary)} aria-label={t`Dashboard summary`}>
      <div className={clsx(styles.balance, mobileStyles.balance)}>
        <dt>
          <span title={t`Value of your open investments`}>{model.balanceHeadline}</span>
          <span className={mobileStyles.balanceCurrency}>{model.reportingCurrency}</span>
        </dt>
        <dd className={clsx(styles.balanceValue, mobileStyles.balanceValue)}>{model.formattedBalance ?? unavailable}</dd>
        {model.hasOpenReturn && (
          <dd className={clsx(styles.balanceChange, mobileStyles.balanceChange)}>
            {model.formattedOpenReturnPercent != null && (
              <FinanceBadge className={styles.balanceBadge} tone={model.openReturnTone}>
                {model.formattedOpenReturnPercent}
              </FinanceBadge>
            )}
            <strong data-tone={model.openReturnTone}>{model.formattedOpenReturn ?? unavailable}</strong>
            <Trans comment="The gain or loss on investments the user still holds">On open positions</Trans>
          </dd>
        )}
        {showInlineDaily && (
          <dd className={clsx(styles.balanceChange, mobileStyles.balanceChange)}>
            <span>
              <Trans comment="Change in the user's own investments during a verified market session">Daily change</Trans>
            </span>
            {model.dailyChanges.map(({ currencyCode, tone, formattedChange, formattedPercent, sessionDate, formattedDate }) => (
              <span key={currencyCode} className={mobileStyles.inlineDaily}>
                <strong data-tone={tone}>
                  {formattedChange}
                  {formattedPercent != null && ` (${formattedPercent})`}
                </strong>
                {sessionDate && formattedDate && <time dateTime={sessionDate}>{formattedDate}</time>}
              </span>
            ))}
          </dd>
        )}
        {model.partial && (
          <dd className={clsx(styles.balanceChange, mobileStyles.balanceChange)}>
            <Trans comment="Open positions covered by the displayed subtotal">
              {model.valuedPositionCount} of {model.openPositionCount} positions valued
            </Trans>
          </dd>
        )}
        {model.fxReference && <dd className={clsx(styles.balanceChange, mobileStyles.balanceChange)}>{model.fxReference}</dd>}
      </div>

      <div className={mobileStyles.realized}>
        <dt>
          <button
            className={mobileStyles.realizedToggle}
            type="button"
            aria-pressed={model.thisMonth}
            title={model.periodAction}
            onClick={model.togglePeriod}>
            {model.thisMonth ? (
              <Trans comment="Mobile metric for gains or losses on investments sold this month">Realized (This month)</Trans>
            ) : (
              <Trans comment="Mobile metric for gains or losses on all investments sold">Realized (All time)</Trans>
            )}
          </button>
        </dt>
        {model.realizedEntries.length === 0 && <dd className={clsx(styles.metricValue, mobileStyles.metricValue)}>{model.zeroRealized}</dd>}
        {model.realizedEntries.map((entry) => (
          <dd key={entry.currencyCode} className={clsx(styles.metricValue, mobileStyles.metricValue)}>
            <span data-tone={entry.tone}>
              {model.showRealizedCurrencyCode && <small className={styles.amountCurrency}>{entry.currencyCode}</small>}
              {entry.formattedProfit ?? unavailable}
            </span>
            {entry.hasPartialCoverage && (
              <small className={clsx(styles.metricDetail, mobileStyles.metricDetail)}>
                <Trans comment="Coverage of realized sale results">
                  {entry.coveredSaleCount} of {entry.saleCount} sales covered
                </Trans>
              </small>
            )}
          </dd>
        ))}
      </div>

      <div className={mobileStyles.wins}>
        <dt>
          <Trans comment="The share of recorded sales that made a profit">Win rate</Trans>
        </dt>
        <dd className={clsx(styles.metricValue, mobileStyles.metricValue, mobileStyles.inlineWin)}>
          {model.winRate.formatted ?? unavailable}
          {model.winRate.formatted != null && (
            <small className={clsx(styles.metricDetail, mobileStyles.metricDetail)}>
              <Plural
                value={model.winRate.saleCount}
                one="(# sale)"
                other="(# sales)"
                comment="Number of sales used for the dashboard win rate"
              />
            </small>
          )}
        </dd>
        {model.winRate.hasPartialCoverage && (
          <dd className={clsx(styles.metricDetail, mobileStyles.metricDetail)}>
            <Trans comment="How many sales have a known profit or loss">
              {model.winRate.coveredSaleCount} of {model.winRate.saleCount} sales covered
            </Trans>
          </dd>
        )}
      </div>
    </dl>
  );
}
