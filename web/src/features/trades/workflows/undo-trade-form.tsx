import { Trans, useLingui } from '@lingui/react/macro';
import { Alert, Button, Checkbox, Stack, Text } from '@mantine/core';
import { useQueryClient } from '@tanstack/react-query';
import { type FormEvent, useState } from 'react';
import { parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import type { components } from '~/api/schema';
import { alerts } from '~/shared/feedback/alerts';
import { useFormat } from '~/shared/format/use-format';
import { TradeBadge } from '../components/trades-list/trade-details';
import { invalidateInvestmentQueries } from '../invalidate-investment-queries';
import styles from './undo-trade-form.module.css';

export function UndoTradeForm({
  trade,
  onClose,
  onPendingChange
}: {
  trade: components['schemas']['TradeResponse'];
  onClose: () => void;
  onPendingChange?: (pending: boolean) => void;
}) {
  const { t } = useLingui();
  const format = useFormat();
  const client = useQueryClient();
  const { assetSymbol: symbol, currencyCode, portfolio } = trade.position;
  const [hasConfirmed, setHasConfirmed] = useState(false);

  const mutation = $api.useMutation('post', '/api/portfolios/{portfolioId}/trades/{tradeId}/undo', {
    onMutate: () => {
      onPendingChange?.(true);
    },
    onSuccess: () => {
      onPendingChange?.(false);
      onClose();
      alerts.success(t`Trade undone for ${symbol}.`);
      return invalidateInvestmentQueries(client);
    },
    onError: (error) => {
      onPendingChange?.(false);
      const { detail, title } = parseApiError(error);
      alerts.error(detail ?? title ?? t`Could not undo the trade. Try again.`);
    }
  });

  function handleFormSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!hasConfirmed || mutation.isPending) return;
    mutation.mutate({ params: { path: { portfolioId: portfolio.id, tradeId: trade.id } } });
  }

  return (
    <form onSubmit={handleFormSubmit}>
      <Stack gap="md">
        <div className={styles.heading}>
          <Text size="md" fw={500}>
            <Trans comment="The symbol is the ticker for the selected recorded trade">
              Undo trade for <strong>{symbol}</strong>
            </Trans>
          </Text>
          <TradeBadge type={trade.type} />
        </div>

        <dl className={styles.summary}>
          <div>
            <dt>
              <Trans>Portfolio</Trans>
            </dt>
            <dd>{portfolio.name}</dd>
          </div>
          <div>
            <dt>
              <Trans>Date</Trans>
            </dt>
            <dd>
              <time dateTime={trade.executedAt}>{format.toFullDateTime(new Date(trade.executedAt))}</time>
            </dd>
          </div>
          <div>
            <dt>
              <Trans>Quantity</Trans>
            </dt>
            <dd>{format.number(trade.quantity, { maximumFractionDigits: 20 })}</dd>
          </div>
          <div>
            <dt>
              <Trans comment="Unit price of a financial asset">Price</Trans>
            </dt>
            <dd>{format.toCurrency(trade.price, false, currencyCode)}</dd>
          </div>
          <div>
            <dt>
              <Trans>Total</Trans>
            </dt>
            <dd>{format.toCurrency(trade.grossAmount, false, currencyCode)}</dd>
          </div>
        </dl>

        <Alert
          title={t({ comment: 'Heading before explaining the permanent removal of a recorded trade', message: 'Warning' })}
          color="loss"
          variant="light">
          <Trans>This will permanently remove this trade record. This action cannot be reversed.</Trans>
        </Alert>

        <Checkbox
          label={t`I understand this action is permanent`}
          checked={hasConfirmed}
          disabled={mutation.isPending}
          onChange={(e) => setHasConfirmed(e.currentTarget.checked)}
        />

        <div className={styles.actions}>
          <Button type="button" variant="default" onClick={onClose} disabled={mutation.isPending}>
            <Trans>Cancel</Trans>
          </Button>
          <Button type="submit" color="loss" loading={mutation.isPending} disabled={!hasConfirmed}>
            <Trans>Confirm removal</Trans>
          </Button>
        </div>
      </Stack>
    </form>
  );
}
