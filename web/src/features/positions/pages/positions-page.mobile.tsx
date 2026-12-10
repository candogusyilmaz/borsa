import { Trans, useLingui } from '@lingui/react/macro';
import { useDisclosure } from '@mantine/hooks';
import { IconAdjustmentsHorizontal, IconCheck, IconSearch } from '@tabler/icons-react';
import { useId, useState } from 'react';
import { AccountMenu } from '~/app/shell/account-menu/account-menu';
import { AddTradeButton } from '~/features/trades/components/add-trade-button/add-trade-button';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { PortfolioFilters } from '../components/portfolio-filters/portfolio-filters';
import { PositionSearch } from '../components/position-search/position-search';
import { PositionsSummary } from '../components/positions-summary/positions-summary';
import { PositionsState } from '../components/positions-view/position-cells';
import { PositionList } from '../components/positions-view/position-list';
import type { PositionsPageModel } from '../hooks/use-positions-page';
import { POSITION_SORT_OPTIONS } from '../positions-page-data';
import mobileStyles from './positions-page.mobile.module.css';
import styles from './positions-page.module.css';

export function PositionsPageMobile({ model }: { model: PositionsPageModel }) {
  const { t } = useLingui();
  const [sortOpen, sort] = useDisclosure();
  const [searchOpen, setSearchOpen] = useState(false);
  const searchId = useId();
  const showSearch = searchOpen || !!model.search;
  const showPortfolio = model.portfolios.length > 1 && model.portfolioId == null;

  return (
    <div className={styles.page}>
      <header className={mobileStyles.toolbar}>
        <h1>
          <Trans>Positions</Trans>
        </h1>
        <div className={mobileStyles.controls}>
          <button
            type="button"
            className={mobileStyles.iconButton}
            aria-label={t`Search positions`}
            aria-expanded={showSearch}
            aria-controls={showSearch ? searchId : undefined}
            onClick={() => {
              const nextOpen = !showSearch;
              setSearchOpen(nextOpen);
              if (!nextOpen) model.setSearch('');
            }}>
            <IconSearch size={16} aria-hidden="true" />
          </button>
          <button
            type="button"
            className={mobileStyles.iconButton}
            data-active={model.order !== 'value' || undefined}
            aria-label={t`Sort positions`}
            aria-pressed={model.order !== 'value'}
            aria-haspopup="dialog"
            aria-expanded={sortOpen}
            onClick={sort.open}>
            <IconAdjustmentsHorizontal size={16} aria-hidden="true" />
          </button>
          <AddTradeButton compact />
          <AccountMenu />
        </div>
      </header>
      {showSearch && (
        <div className={mobileStyles.searchWrap}>
          <PositionSearch
            id={searchId}
            value={model.search}
            onChange={(value) => {
              setSearchOpen(true);
              model.setSearch(value);
            }}
            focus={searchOpen}
            rootClassName={mobileStyles.searchRoot}
            inputClassName={mobileStyles.searchInput}
          />
        </div>
      )}
      <PositionsSummary valuations={model.valuations} ready={model.query.isSuccess} headingAs="div" className={mobileStyles.summary} />
      <PortfolioFilters
        portfolios={model.portfolios}
        selected={model.portfolioId}
        onSelect={model.selectPortfolio}
        className={mobileStyles.filters}
      />
      <PositionsState model={model} market hasActiveFilters={model.hasActiveFilters} onClearFilters={model.clearFilters}>
        <PositionList
          positions={model.positions}
          select={model.selectPosition}
          showPortfolio={showPortfolio}
          market={{ weights: model.weights, selectedId: model.inlinePosition?.id, inlineDetails: model.inlineDetails }}
        />
      </PositionsState>
      <ResponsiveOverlay
        opened={sortOpen}
        onClose={sort.close}
        title={t({ comment: 'Title of the mobile positions sort options sheet', message: 'Sort by' })}
        drawerClassNames={{
          content: mobileStyles.sortSheet,
          header: mobileStyles.sortHeader,
          title: mobileStyles.sortTitle,
          body: mobileStyles.sortBody,
          overlay: mobileStyles.sortBackdrop
        }}>
        <ul className={mobileStyles.sortList}>
          {POSITION_SORT_OPTIONS.map((option) => (
            <li key={option.value}>
              <button
                type="button"
                aria-pressed={model.order === option.value}
                onClick={() => {
                  model.setOrder(option.value);
                  sort.close();
                }}>
                {t(option.label)}
                {model.order === option.value && <IconCheck size={16} aria-hidden="true" />}
              </button>
            </li>
          ))}
        </ul>
      </ResponsiveOverlay>
    </div>
  );
}
