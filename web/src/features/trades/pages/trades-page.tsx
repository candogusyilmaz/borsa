import { Trans } from '@lingui/react/macro';
import { Title } from '@mantine/core';
import { TradesList } from '../components/trades-list/trades-list';

export function TradesPage() {
  return (
    <>
      <Title order={1} mb="md" className="member-page-title">
        <Trans>Trades</Trans>
      </Title>
      <TradesList />
    </>
  );
}
