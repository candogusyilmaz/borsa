import { useLingui } from '@lingui/react/macro';
import { IconArrowsSort } from '@tabler/icons-react';
import { useId, useRef } from 'react';
import { AddTradeButton } from '~/features/trades/components/add-trade-button/add-trade-button';
import { PortfolioFilters } from '../components/portfolio-filters/portfolio-filters';
import { PositionSearch } from '../components/position-search/position-search';
import { PositionsSummary } from '../components/positions-summary/positions-summary';
import { PositionsState } from '../components/positions-view/position-cells';
import { InlinePositionInspector } from '../components/positions-view/position-inspector';
import { PositionTable } from '../components/positions-view/position-table';
import type { PositionsPageModel } from '../hooks/use-positions-page';
import { POSITION_SORT_OPTIONS } from '../positions-page-data';
import desktopStyles from './positions-page.desktop.module.css';
import styles from './positions-page.module.css';

export function PositionsPageDesktop({ model }: { model: PositionsPageModel }) {
  const { t } = useLingui();
  const table = useRef<HTMLDivElement>(null);
  const inspectorId = useId();
  const showPortfolio = model.portfolios.length > 1 && model.portfolioId == null;

  function closeInline() {
    model.closeInline();
    table.current?.querySelector<HTMLButtonElement>('tr[data-selected] button')?.focus();
  }

  return (
    <div className={styles.page}>
      <header className={desktopStyles.hero}>
        <PositionsSummary valuations={model.valuations} ready={model.query.isSuccess} headingAs="h1" />
        <AddTradeButton className={desktopStyles.addTrade} />
      </header>
      <div className={desktopStyles.toolbar}>
        <PortfolioFilters portfolios={model.portfolios} selected={model.portfolioId} onSelect={model.selectPortfolio} />
        <div className={desktopStyles.controls}>
          <PositionSearch value={model.search} onChange={model.setSearch} rootClassName={desktopStyles.searchRoot} />
          <div className={desktopStyles.select}>
            <IconArrowsSort size={14} aria-hidden="true" />
            <select
              value={model.order}
              aria-label={t`Sort positions`}
              onChange={(event) => {
                const selected = POSITION_SORT_OPTIONS.find((option) => option.value === event.currentTarget.value);
                if (selected) model.setOrder(selected.value);
              }}>
              {POSITION_SORT_OPTIONS.map((option) => (
                <option key={option.value} value={option.value}>
                  {t(option.label)}
                </option>
              ))}
            </select>
          </div>
        </div>
      </div>
      <div className={desktopStyles.masterDetail} data-inspector={!!model.inlinePosition || undefined}>
        <div className={desktopStyles.results} ref={table}>
          <PositionsState model={model} market hasActiveFilters={model.hasActiveFilters} onClearFilters={model.clearFilters}>
            <PositionTable
              positions={model.positions}
              select={model.selectPosition}
              showPortfolio={showPortfolio}
              market={{
                weights: model.weights,
                selectedId: model.inlinePosition?.id,
                inlineDetails: model.inlineDetails,
                inspectorId,
                order: model.order,
                onOrderChange: model.setOrder
              }}
            />
          </PositionsState>
        </div>
        {model.inlinePosition && (
          <InlinePositionInspector
            id={inspectorId}
            position={model.inlinePosition}
            onClose={closeInline}
            weight={model.weights.get(model.inlinePosition.id)}
            market
          />
        )}
      </div>
    </div>
  );
}
