import { Trans, useLingui } from '@lingui/react/macro';
import { IconCheck } from '@tabler/icons-react';
import styles from './portfolio-selector.module.css';

export function PortfolioSelectorStatus({ pending, error, empty }: { pending: boolean; error: boolean; empty: boolean }) {
  if (pending)
    return (
      <output className={styles.status}>
        <Trans>Loading portfolios…</Trans>
      </output>
    );
  if (error)
    return (
      <p className={styles.status} role="alert">
        <Trans>Could not load portfolios.</Trans>
      </p>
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
  const { t } = useLingui();
  return (
    <span className={styles.choiceContent}>
      <span className={styles.choiceName}>
        <strong>{name}</strong>
        {selected && <IconCheck size={15} aria-label={t`Current portfolio`} />}
      </span>
    </span>
  );
}
