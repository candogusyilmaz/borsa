import { msg } from '@lingui/core/macro';
import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { CloseButton, TextInput } from '@mantine/core';
import { useDisclosure, useMediaQuery } from '@mantine/hooks';
import { IconAdjustmentsHorizontal, IconArrowsSort, IconCheck, IconSearch } from '@tabler/icons-react';
import { useEffect, useId, useRef, useState } from 'react';
import type { components } from '~/api/schema';
import { AddTradeButton } from '~/features/trades/components/add-trade-button/add-trade-button';
import { FinanceBadge } from '~/shared/components/finance-badge/finance-badge';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { getFinanceTone } from '~/shared/format/finance-tone';
import { useFormat } from '~/shared/format/use-format';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { InlinePositionInspector, PositionInspector } from '../components/positions-view/position-inspector';
import { MobilePositionList, PositionsState, PositionTable } from '../components/positions-view/positions-view';
import { usePositions } from '../hooks/use-positions';
import type { Position } from '../hooks/use-positions-view';
import { getPositionsPageData, type PositionOrder } from '../positions-page-data';
import styles from './positions-page.module.css';

const sortOptions = [
  { value: 'value', label: msg({ message: 'Highest value', comment: 'Sort by current market value, largest holding first' }) },
  { value: 'symbol', label: msg({ message: 'Alphabetical (A–Z)', comment: 'Sort positions by ticker symbol' }) },
  { value: 'profit', label: msg({ message: 'Highest profit', comment: 'Sort by unrealized profit amount in the position currency' }) },
  { value: 'return-high', label: msg({ message: 'Highest return (%)', comment: 'Sort by unrealized percentage return, largest first' }) },
  { value: 'return-low', label: msg({ message: 'Lowest return (%)', comment: 'Sort by unrealized percentage return, smallest first' }) }
] as const;

export function PositionsPage() {
  const all = usePositions();
  const { i18n } = useLingui();
  const isMobile = useIsMobile();
  const inlineDetails = useMediaQuery('(min-width: 64em)', false, { getInitialValueInEffect: false });
  const [search, setSearch] = useState('');
  const [portfolioId, setPortfolioId] = useState<string | null>(null);
  const [order, setOrder] = useState<PositionOrder>('value');
  const [inlineId, setInlineId] = useState<string | null>();
  const [overlayId, setOverlayId] = useState<string>();
  const scoped = usePositions(portfolioId ?? undefined, portfolioId != null);
  const query = portfolioId == null ? all : scoped;
  const valuations = query.data?.valuations ?? [];
  const positions = getPositionsPageData(query.data?.positions ?? [], search, order, i18n.locale);
  const weights = new Map(
    valuations.flatMap(({ allocation }) => allocation.map(({ positionId, weightPercentage }) => [positionId, weightPercentage] as const))
  );
  const portfolios = [...new Map((all.data?.positions ?? []).map(({ portfolio }) => [portfolio.id, portfolio])).values()];
  const model = { query, positions, search };

  const inlinePosition = inlineDetails
    ? inlineId === undefined
      ? positions[0]
      : positions.find((position) => position.id === inlineId)
    : undefined;
  const overlayPosition = positions.find((position) => position.id === overlayId);
  const overlay = (
    <PositionInspector
      position={overlayPosition}
      onClose={() => setOverlayId(undefined)}
      weight={overlayPosition && weights.get(overlayPosition.id)}
      market
    />
  );

  function select(position: Position) {
    if (inlineDetails) setInlineId(inlinePosition?.id === position.id ? null : position.id);
    else setOverlayId(position.id);
  }

  const table = useRef<HTMLDivElement>(null);
  function closeInline() {
    setInlineId(null);
    table.current?.querySelector<HTMLButtonElement>('tr[data-selected] button')?.focus();
  }

  const filters = (
    <PortfolioFilters
      portfolios={portfolios}
      selected={portfolioId}
      onSelect={(id) => {
        setPortfolioId(id);
        if (inlineId !== null) setInlineId(undefined);
      }}
    />
  );
  const rows = {
    positions: positions,
    select,
    showPortfolio: true,
    market: { weights: weights, selectedId: inlinePosition?.id, inlineDetails }
  };
  const summary = <PositionsSummary valuations={valuations} ready={query.isSuccess} mobile={isMobile} />;

  if (isMobile) {
    return (
      <div className={styles.page}>
        <MobileToolbar search={search} onSearch={setSearch} order={order} onOrder={setOrder} />
        {summary}
        {filters}
        <PositionsState model={model} market>
          <MobilePositionList {...rows} />
        </PositionsState>
        {overlay}
      </div>
    );
  }

  return (
    <div className={styles.page}>
      <header className={styles.hero}>
        {summary}
        <AddTradeButton className={styles.addTrade} />
      </header>
      <div className={styles.toolbar}>
        {filters}
        <div className={styles.controls}>
          <PositionSearch value={search} onChange={setSearch} />
          <DesktopSort value={order} onChange={setOrder} />
        </div>
      </div>
      <div className={styles.masterDetail} data-inspector={!!inlinePosition || undefined}>
        <div className={styles.results} ref={table}>
          <PositionsState model={model} market>
            <PositionTable {...rows} />
          </PositionsState>
        </div>
        {inlinePosition && (
          <InlinePositionInspector position={inlinePosition} onClose={closeInline} weight={weights.get(inlinePosition.id)} market />
        )}
      </div>
      {overlay}
    </div>
  );
}

function PositionsSummary({
  valuations,
  ready,
  mobile
}: {
  valuations: components['schemas']['Valuation'][];
  ready: boolean;
  mobile: boolean;
}) {
  const format = useFormat();
  return (
    <div className={styles.summary}>
      {mobile ? (
        <div className={styles.eyebrow}>
          <Trans>Invested asset value</Trans>
        </div>
      ) : (
        <h1 className={styles.eyebrow}>
          <Trans>Open positions</Trans>
        </h1>
      )}
      {!valuations.length && <strong className={styles.value}>{ready ? format.number(0) : '—'}</strong>}
      {valuations.map(
        ({
          currencyCode,
          pricedMarketValue,
          remainingCostBasis,
          unrealizedProfit,
          unrealizedReturnPercentage,
          openPositionCount,
          valuedPositionCount
        }) => {
          const partial = valuedPositionCount < openPositionCount;
          const gain =
            unrealizedProfit == null ? null : format.currency(unrealizedProfit, { currency: currencyCode, signDisplay: 'exceptZero' });
          const percent =
            unrealizedReturnPercentage == null
              ? null
              : format.toLocalePercentage(unrealizedReturnPercentage, 2, { signDisplay: 'exceptZero' });
          return (
            <div key={currencyCode} className={styles.balance}>
              <div className={styles.valueLine}>
                <span className={styles.currency}>{currencyCode}</span>
                <strong className={styles.value}>
                  {pricedMarketValue == null ? '—' : format.toCurrency(pricedMarketValue, false, currencyCode)}
                </strong>
                {gain != null && (
                  <FinanceBadge className={styles.badge} tone={getFinanceTone(unrealizedProfit)}>
                    <Trans comment="Unrealized money gain beside the total invested asset value">Unrealized P&L</Trans> {gain}
                    {percent && <> ({percent})</>}
                  </FinanceBadge>
                )}
              </div>
              <div className={styles.summaryMeta}>
                {partial ? (
                  <Trans comment="Valuation coverage, priced positions out of all open positions">
                    Priced subtotal · {valuedPositionCount} of {openPositionCount} positions
                  </Trans>
                ) : (
                  <Plural value={openPositionCount} one="# open position" other="# open positions" />
                )}
                {remainingCostBasis != null && (
                  <>
                    {' '}
                    · <Trans>{format.toCurrency(remainingCostBasis, false, currencyCode)} remaining cost basis</Trans>
                  </>
                )}
              </div>
            </div>
          );
        }
      )}
    </div>
  );
}

function PortfolioFilters({
  portfolios,
  selected,
  onSelect
}: {
  portfolios: components['schemas']['PortfolioSummary'][];
  selected: string | null;
  onSelect: (value: string | null) => void;
}) {
  const { t } = useLingui();
  return (
    <fieldset
      className={styles.portfolios}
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

function PositionSearch({
  value,
  onChange,
  focus,
  id
}: {
  value: string;
  onChange: (value: string) => void;
  focus?: boolean;
  id?: string;
}) {
  const { t } = useLingui();
  const input = useRef<HTMLInputElement>(null);
  useEffect(() => {
    if (focus) input.current?.focus();
  }, [focus]);

  return (
    <TextInput
      id={id}
      ref={input}
      classNames={{ root: styles.search, input: styles.input }}
      size="xs"
      aria-label={t`Search positions`}
      placeholder={focus ? t`Search stocks or portfolios…` : t`Search stocks…`}
      leftSection={<IconSearch size={14} aria-hidden="true" />}
      rightSection={
        value && (
          <CloseButton
            size="xs"
            aria-label={t`Clear search`}
            onClick={() => {
              onChange('');
              input.current?.focus();
            }}
          />
        )
      }
      value={value}
      onChange={(event) => onChange(event.currentTarget.value)}
    />
  );
}

interface SortProps {
  value: PositionOrder;
  onChange: (value: PositionOrder) => void;
}

function DesktopSort({ value, onChange }: SortProps) {
  const { t } = useLingui();
  return (
    <div className={styles.select}>
      <IconArrowsSort size={14} aria-hidden="true" />
      <select
        value={value}
        aria-label={t`Sort positions`}
        onChange={(event) => {
          const selected = sortOptions.find((option) => option.value === event.currentTarget.value);
          if (selected) onChange(selected.value);
        }}>
        {sortOptions.map((option) => (
          <option key={option.value} value={option.value}>
            {t(option.label)}
          </option>
        ))}
      </select>
    </div>
  );
}

function MobileToolbar({
  search,
  onSearch,
  order,
  onOrder
}: {
  search: string;
  onSearch: (value: string) => void;
  order: PositionOrder;
  onOrder: (value: PositionOrder) => void;
}) {
  const { t } = useLingui();
  const [sortOpen, sort] = useDisclosure();
  const [searchOpen, setSearchOpen] = useState(false);
  const searchId = useId();
  const showSearch = searchOpen || !!search;
  return (
    <>
      <header className={styles.mobileToolbar}>
        <h1>
          <Trans>Positions</Trans>
        </h1>
        <div className={styles.mobileControls}>
          <button
            type="button"
            className={styles.iconButton}
            aria-label={t`Search positions`}
            aria-expanded={showSearch}
            aria-controls={showSearch ? searchId : undefined}
            onClick={() => {
              setSearchOpen(!showSearch);
              if (showSearch) onSearch('');
            }}>
            <IconSearch size={16} aria-hidden="true" />
          </button>
          <button
            type="button"
            className={styles.iconButton}
            data-active={order !== 'value' || undefined}
            aria-label={t`Sort positions`}
            aria-haspopup="dialog"
            onClick={sort.open}>
            <IconAdjustmentsHorizontal size={16} aria-hidden="true" />
          </button>
        </div>
      </header>
      {showSearch && (
        <div className={styles.mobileSearch}>
          <PositionSearch id={searchId} value={search} onChange={onSearch} focus={searchOpen} />
        </div>
      )}
      <ResponsiveOverlay
        opened={sortOpen}
        onClose={sort.close}
        title={t({ comment: 'Title of the mobile positions sort options sheet', message: 'Sort by' })}
        drawerClassNames={{ content: styles.sortSheet, header: styles.sortHeader, body: styles.sortBody, overlay: styles.sortBackdrop }}>
        <ul className={styles.sortList}>
          {sortOptions.map((option) => (
            <li key={option.value}>
              <button
                type="button"
                aria-pressed={order === option.value}
                onClick={() => {
                  onOrder(option.value);
                  sort.close();
                }}>
                {t(option.label)}
                {order === option.value && <IconCheck size={16} aria-hidden="true" />}
              </button>
            </li>
          ))}
        </ul>
      </ResponsiveOverlay>
    </>
  );
}
