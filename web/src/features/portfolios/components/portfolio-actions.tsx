import { Trans, useLingui } from '@lingui/react/macro';
import { Button } from '@mantine/core';
import { IconMinus, IconPlus } from '@tabler/icons-react';
import { useTradeModalStore } from '~/features/trades';
import styles from '../pages/portfolio-page.module.css';

export function PortfolioActions({ portfolioId, disabled = false }: { portfolioId: string; disabled?: boolean }) {
  const { t } = useLingui();
  const openTrade = useTradeModalStore((state) => state.open);

  return (
    <fieldset className={styles.actions} aria-label={t`Portfolio trade actions`}>
      <Button
        leftSection={<IconPlus size={16} aria-hidden="true" />}
        disabled={disabled}
        onClick={() => openTrade('Buy', undefined, portfolioId)}>
        <Trans comment="Button or filter for a purchase of an asset">Buy</Trans>
      </Button>
      <Button
        leftSection={<IconMinus size={16} aria-hidden="true" />}
        variant="default"
        disabled={disabled}
        onClick={() => openTrade('Sell', undefined, portfolioId)}>
        <Trans comment="Button or filter for a sale of an asset">Sell</Trans>
      </Button>
    </fieldset>
  );
}
