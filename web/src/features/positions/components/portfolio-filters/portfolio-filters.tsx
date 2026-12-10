import { Trans, useLingui } from '@lingui/react/macro';
import clsx from 'clsx';
import type { components } from '~/api/schema';
import styles from './portfolio-filters.module.css';

interface PortfolioFiltersProps {
  portfolios: components['schemas']['PortfolioSummary'][];
  selected: string | null;
  onSelect: (value: string | null) => void;
  className?: string;
}

export function PortfolioFilters({ portfolios, selected, onSelect, className }: PortfolioFiltersProps) {
  const { t } = useLingui();
  if (portfolios.length <= 1) return null;

  return (
    <fieldset
      className={clsx(styles.portfolios, className)}
      aria-label={t({ message: 'Filter by portfolio', comment: 'Label for the row of position filter buttons' })}>
      <button type="button" aria-pressed={selected == null} onClick={() => onSelect(null)}>
        <Trans>All</Trans>
      </button>
      {portfolios.map(({ id, name }) => (
        <button key={id} type="button" aria-pressed={id === selected} onClick={() => onSelect(id)} title={name}>
          {name}
        </button>
      ))}
    </fieldset>
  );
}
