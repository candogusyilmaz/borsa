import { Trans, useLingui } from '@lingui/react/macro';
import { Loader, NumberInput } from '@mantine/core';
import { IconX } from '@tabler/icons-react';
import { useId, useState } from 'react';
import { useFormat } from '~/shared/format/use-format';
import { useLockedIsMobile } from '~/shared/hooks/use-is-mobile';
import { AssetPicker } from './asset-picker';
import { DatePickerRow } from './date-picker-row';
import { PortfolioPickerRow } from './portfolio-picker';
import { type TradeSide, useTradeModalStore } from './store';
import { TradeModalDesktop } from './trade-modal.desktop';
import { TradeModalMobile } from './trade-modal.mobile';
import styles from './trade-modal.module.css';
import { getHeroLayout, getPriceInputWidth, useTradeForm } from './use-trade-form';

export function TradeModal() {
  const { opened, sessionId, type, assetId, portfolioId, currencyCode, close } = useTradeModalStore();
  const isMobile = useLockedIsMobile(opened);
  const [sideOverride, setSideOverride] = useState<{ sessionId: number; side: TradeSide }>();
  const [isPending, setIsPending] = useState(false);

  const activeSide = sideOverride?.sessionId === sessionId ? sideOverride.side : type;

  function handleClose() {
    if (isPending) return;
    close();
  }

  const dialogTitle = activeSide === 'Buy' ? <Trans>Buy an asset</Trans> : <Trans>Sell an asset</Trans>;
  const body = (
    <TradeModalForm
      key={sessionId}
      initialSide={type}
      initialAssetId={assetId}
      initialPortfolioId={portfolioId}
      initialCurrency={currencyCode}
      autoFocusEnabled={!isMobile}
      opened={opened}
      onClose={handleClose}
      onSideChange={(side) => setSideOverride({ sessionId, side })}
      onPendingChange={setIsPending}
    />
  );

  if (isMobile) {
    return (
      <TradeModalMobile opened={opened} onClose={handleClose} closeDisabled={isPending} title={dialogTitle}>
        {body}
      </TradeModalMobile>
    );
  }

  return (
    <TradeModalDesktop opened={opened} onClose={handleClose} closeDisabled={isPending} title={dialogTitle}>
      {body}
    </TradeModalDesktop>
  );
}

function TradeModalForm({
  initialSide,
  initialAssetId,
  initialPortfolioId,
  initialCurrency,
  autoFocusEnabled,
  opened,
  onClose,
  onSideChange,
  onPendingChange
}: {
  initialSide: TradeSide;
  initialAssetId?: string;
  initialPortfolioId?: string;
  initialCurrency?: string;
  autoFocusEnabled: boolean;
  opened: boolean;
  onClose: () => void;
  onSideChange: (side: TradeSide) => void;
  onPendingChange: (pending: boolean) => void;
}) {
  const { t } = useLingui();
  const format = useFormat();
  const qtyInputId = useId();
  const priceInputId = useId();
  const noteInputId = useId();
  const amountErrorId = useId();
  const heldHintId = useId();
  const submitErrorId = useId();

  const form = useTradeForm({
    initialSide,
    initialAssetId,
    initialPortfolioId,
    initialCurrency,
    opened,
    onClose,
    onSideChange,
    onPendingChange
  });

  const hero = getHeroLayout(form.qtyValue);
  const priceWidth = getPriceInputWidth(form.priceValue);
  const totalMaxDecimals = form.total > 0 && form.total < 0.01 ? 6 : 2;
  const formattedTotal = form.currencyCode
    ? format.currency(form.total, {
        currency: form.currencyCode,
        minimumFractionDigits: 2,
        maximumFractionDigits: totalMaxDecimals
      })
    : '—';
  const formattedCtaTotal = form.total > 0 ? formattedTotal : '';

  const symbol = form.selectedAsset?.symbol;
  const ctaBaseLabel = symbol
    ? form.side === 'Buy'
      ? t({ comment: 'Primary CTA button to save a buy trade for a selected asset', message: `Save ${symbol} buy` })
      : t({ comment: 'Primary CTA button to save a sell trade for a selected asset', message: `Save ${symbol} sell` })
    : form.side === 'Buy'
      ? t({ comment: 'Primary CTA button to save a buy trade before selecting an asset', message: 'Save buy' })
      : t({ comment: 'Primary CTA button to save a sell trade before selecting an asset', message: 'Save sell' });

  const availableFormatted = form.heldPosition
    ? form.heldPosition.availableQuantity.replace('.', form.numberSeparators.decimalSeparator)
    : '';

  const hasAmountError = form.invalidQuantity || form.invalidPrice;
  const qtyDescribedBy =
    [form.invalidQuantity && amountErrorId, form.exceedsHeld && heldHintId, form.submitError && submitErrorId].filter(Boolean).join(' ') ||
    undefined;
  const priceDescribedBy = [form.invalidPrice && amountErrorId, form.submitError && submitErrorId].filter(Boolean).join(' ') || undefined;

  return (
    <form
      className={styles.container}
      onSubmit={(event) => {
        event.preventDefault();
        form.submit();
      }}>
      <div className={styles.header}>
        <fieldset className={styles.capsule} aria-label={t`Entry type`}>
          <button type="button" disabled title={t`Coming soon`} className={styles.capsuleTab}>
            <Trans comment="Disabled cashflow tab in the add entry modal">Expense</Trans>
          </button>
          <button type="button" disabled title={t`Coming soon`} className={styles.capsuleTab}>
            <Trans comment="Disabled cashflow tab in the add entry modal">Income</Trans>
          </button>
          <button type="button" aria-pressed={true} data-active="true" className={styles.capsuleTab}>
            <Trans comment="Active investment tab in the add entry modal">Investment</Trans>
          </button>
        </fieldset>

        <button type="button" className={styles.closeButton} aria-label={t`Close`} disabled={form.isPending} onClick={onClose}>
          <IconX size={16} stroke={1.75} aria-hidden="true" />
        </button>
      </div>

      <div className={styles.hero}>
        <AssetPicker
          assets={form.selectableAssets}
          selected={form.selectedAsset}
          side={form.side}
          loading={form.assetsLoading}
          error={form.assetsError}
          onRetry={form.retryAssets}
          disabled={form.isPending}
          onSelect={form.selectAsset}
          autoFocus={autoFocusEnabled && !initialAssetId}
          leading={
            <button
              type="button"
              className={styles.sideButton}
              data-side={form.side}
              disabled={form.isPending}
              aria-label={form.side === 'Buy' ? t`Switch to sell` : t`Switch to buy`}
              onClick={form.flipSide}>
              <span>
                {form.side === 'Buy' ? (
                  <Trans context="trade side toggle" comment="Short trade side toggle label for a buy trade">
                    Buy
                  </Trans>
                ) : (
                  <Trans context="trade side toggle" comment="Short trade side toggle label for a sell trade">
                    Sell
                  </Trans>
                )}
              </span>
              <span aria-hidden="true">⇄</span>
            </button>
          }
        />

        <label htmlFor={qtyInputId} className={styles.qtyLabel}>
          <NumberInput
            id={qtyInputId}
            unstyled
            hideControls
            allowNegative={false}
            withKeyboardEvents={false}
            valueIsNumericString
            {...form.numberSeparators}
            inputMode="decimal"
            disabled={form.isPending}
            aria-invalid={form.invalidQuantity || form.exceedsHeld || undefined}
            aria-describedby={qtyDescribedBy}
            value={form.qtyValue}
            onValueChange={({ value }, { source }) => {
              if (source === 'event') form.setQtyValue(value);
            }}
            placeholder="0"
            aria-label={t`Quantity`}
            autoComplete="off"
            data-autofocus={autoFocusEnabled && Boolean(initialAssetId) ? true : undefined}
            data-size={hero.sizeTier}
            classNames={{ input: styles.qtyInput }}
            styles={{
              root: { display: 'contents' },
              wrapper: { display: 'contents' },
              input: { width: `${hero.widthEm}em` }
            }}
          />
          <span className={styles.qtyUnit}>
            <Trans comment="Unit label next to the giant quantity input">units</Trans>
          </span>
        </label>

        <div
          className={styles.pricePill}
          data-invalid={form.invalidPrice || undefined}
          data-disabled={!form.selectedAsset || form.isPending || undefined}>
          <span className={styles.pricePrefix}>
            <span aria-hidden="true">×</span>
            {form.canCycleCurrency ? (
              <button
                type="button"
                className={styles.currencyCycle}
                disabled={form.isPending}
                aria-label={`${t`Currency`}: ${form.currencyCode ?? form.currencySymbol}`}
                onClick={form.cycleCurrency}>
                {form.currencySymbol}
              </button>
            ) : (
              <span>{form.currencySymbol}</span>
            )}
          </span>
          <NumberInput
            id={priceInputId}
            unstyled
            hideControls
            allowNegative={false}
            withKeyboardEvents={false}
            valueIsNumericString
            {...form.numberSeparators}
            inputMode="decimal"
            disabled={!form.selectedAsset || form.isPending}
            aria-invalid={form.invalidPrice || undefined}
            aria-describedby={priceDescribedBy}
            value={form.priceValue}
            onValueChange={({ value }, { source }) => {
              if (source === 'event') form.setPriceValue(value);
            }}
            placeholder={`0${form.numberSeparators.decimalSeparator}00`}
            aria-label={t({ comment: 'Unit price of a financial asset', message: 'Price' })}
            autoComplete="off"
            classNames={{ input: styles.priceInput }}
            styles={{
              root: { display: 'contents' },
              wrapper: { display: 'contents' },
              input: { width: priceWidth }
            }}
          />
        </div>

        <div className={styles.totalLine}>
          <Trans>
            Estimated total <strong>{formattedTotal}</strong>
          </Trans>
        </div>

        {hasAmountError && (
          <output id={amountErrorId} role="alert" className={styles.inlineError}>
            <Trans>Enter positive amounts with up to 20 whole digits and 18 decimal places.</Trans>
          </output>
        )}
        {form.side === 'Sell' && form.heldPosition && (
          <button
            id={heldHintId}
            type="button"
            disabled={form.isPending}
            className={form.exceedsHeld ? styles.inlineErrorButton : styles.inlineAction}
            onClick={form.fillMaxHeld}>
            {form.exceedsHeld ? (
              <span role="alert">
                <Trans>Only {availableFormatted} units available</Trans>
              </span>
            ) : (
              <Trans comment="Trade form action fills the exact available quantity for a full liquidation">Sell all</Trans>
            )}
          </button>
        )}
        {form.submitError && (
          <p id={submitErrorId} role="alert" className={styles.inlineError}>
            {form.submitError}
          </p>
        )}
      </div>

      <div className={styles.metaList}>
        <PortfolioPickerRow
          portfolios={form.portfolios}
          selected={form.activePortfolio}
          loading={form.portfoliosLoading}
          error={form.portfoliosError}
          onRetry={form.retryPortfolios}
          disabled={form.isPending}
          onSelect={form.selectPortfolio}
        />
        <DatePickerRow value={form.executedAt} disabled={form.isPending} onChange={form.setExecutedAt} />
        <div className={styles.metaRow}>
          <label htmlFor={noteInputId} className={styles.metaLabel}>
            <Trans>Note</Trans>
          </label>
          <input
            id={noteInputId}
            type="text"
            disabled={form.isPending}
            value={form.note}
            onChange={(e) => form.setNote(e.currentTarget.value)}
            placeholder={t`Optional…`}
            autoComplete="off"
            className={styles.noteInput}
          />
        </div>
      </div>

      <div className={styles.footer}>
        <button type="submit" disabled={!form.canSubmit} className={styles.submitButton}>
          {form.isPending && <Loader size={14} color="currentColor" aria-hidden="true" />}
          <span>{formattedCtaTotal ? `${ctaBaseLabel} · ${formattedCtaTotal}` : ctaBaseLabel}</span>
        </button>
      </div>
    </form>
  );
}
