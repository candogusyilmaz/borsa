import { Trans } from '@lingui/react/macro';
import { Button } from '@mantine/core';
import { IconCheck } from '@tabler/icons-react';
import styles from './portfolio-selector.module.css';

export function PortfolioSelectorStatus({
  pending,
  error,
  empty,
  isFetching,
  onRetry
}: {
  pending: boolean;
  error: boolean;
  empty: boolean;
  isFetching?: boolean;
  onRetry?: () => void;
}) {
  if (pending)
    return (
      <output className={styles.status}>
        <Trans>Loading portfolios…</Trans>
      </output>
    );
  if (error)
    return (
      <div className={styles.statusError} role="alert">
        <p>
          <Trans>Could not load portfolios.</Trans>
        </p>
        {onRetry && (
          <Button type="button" variant="default" size="xs" loading={isFetching} onClick={onRetry}>
            <Trans>Try again</Trans>
          </Button>
        )}
      </div>
    );
  if (empty)
    return (
      <p className={styles.status}>
        <Trans>No portfolios yet.</Trans>
      </p>
    );
  return null;
}

export function PortfolioChoiceLabel({ name, selected }: { name: string; selected: boolean }) {
  return (
    <span className={styles.choiceContent}>
      <span className={styles.choiceName} data-selected={selected || undefined}>
        {name}
      </span>
      {selected && <IconCheck size={16} aria-hidden="true" />}
    </span>
  );
}
