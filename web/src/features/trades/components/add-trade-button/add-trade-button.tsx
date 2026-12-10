import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Button } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import { useParams } from '@tanstack/react-router';
import clsx from 'clsx';
import { useTradeModalStore } from '~/features/trades/workflows/trade-modal';
import styles from './add-trade-button.module.css';

export function AddTradeButton({ compact, className }: { compact?: boolean; className?: string }) {
  const { t } = useLingui();
  const { portfolioId } = useParams({ strict: false });
  const open = useTradeModalStore((state) => state.open);

  function start() {
    open('Buy', undefined, portfolioId);
  }

  if (compact) {
    return (
      <ActionIcon
        className={className}
        variant="filled"
        aria-label={t({ comment: 'Accessible label of the compact action to record a buy or sell', message: 'Add trade' })}
        onClick={start}>
        <IconPlus size={18} aria-hidden="true" />
      </ActionIcon>
    );
  }

  return (
    <Button className={clsx(styles.addTrade, className)} leftSection={<IconPlus size={16} aria-hidden="true" />} onClick={start}>
      <Trans comment="Primary action to record a new buy or sell trade">Add trade</Trans>
    </Button>
  );
}
