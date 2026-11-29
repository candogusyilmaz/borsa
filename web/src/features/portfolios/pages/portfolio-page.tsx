import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Button, Menu, Tabs } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconArchive, IconChevronDown, IconDots, IconMinus, IconPlus } from '@tabler/icons-react';
import { useState } from 'react';
import { $api } from '~/api/openapi';
import { PortfolioSelector } from '~/features/portfolios';
import { usePositions } from '~/features/positions';
import { PositionInspector } from '~/features/positions/components/positions-view/position-inspector';
import { PositionsView } from '~/features/positions/components/positions-view/positions-view';
import type { Position } from '~/features/positions/hooks/use-positions-view';
import { useTradeModalStore } from '~/features/trades';
import { TradesList } from '~/features/trades/components/trades-list/trades-list';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { ArchivePortfolioModal } from '../components/archive-portfolio/archive-portfolio';
import { EarningsOverview } from '../components/earnings-overview/earnings-overview';
import { PortfolioAllocation, PortfolioOverview } from '../components/portfolio-overview/portfolio-overview';
import styles from './portfolio-page.module.css';

export function PortfolioPage({ portfolioId }: { portfolioId: string }) {
  return <PortfolioContent key={portfolioId} portfolioId={portfolioId} />;
}

function PortfolioContent({ portfolioId }: { portfolioId: string }) {
  const { t } = useLingui();
  const model = usePortfolioView(portfolioId);
  const isMobile = useIsMobile();
  const heading = (
    <div className={styles.titleGroup}>
      <h1>
        <PortfolioSelector className={styles.titleButton}>
          {model.name || t`Portfolio`}
          <IconChevronDown className={styles.mobileChevron} size={16} aria-hidden="true" />
        </PortfolioSelector>
      </h1>
      <PortfolioMenu portfolioId={portfolioId} isMobile={isMobile} />
    </div>
  );
  const actions = <PortfolioActions portfolioId={portfolioId} />;
  const inspector = <PositionInspector position={model.selectedPosition} onClose={model.closePosition} weight={model.selectedWeight} />;

  if (isMobile) {
    return (
      <div className={styles.page}>
        {heading}
        <PortfolioOverview query={model.report} positions={model.positions} />
        {actions}
        <PortfolioSections model={model} isMobile portfolioId={portfolioId} />
        {inspector}
      </div>
    );
  }

  return (
    <div className={styles.page}>
      <div className={styles.heading}>
        {heading}
        {actions}
      </div>
      <PortfolioOverview query={model.report} positions={model.positions} onOpenPosition={model.openPosition} highlight={model.highlight} />
      <PortfolioSections model={model} isMobile={false} portfolioId={portfolioId} />
      {inspector}
    </div>
  );
}

function usePortfolioView(portfolioId: string) {
  const report = $api.useQuery('get', '/api/portfolios/{portfolioId}', { params: { path: { portfolioId } } });
  const positions = usePositions(portfolioId).data?.positions ?? [];
  const [selectedId, setSelectedId] = useState<string>();
  const [hoveredId, setHoveredId] = useState<string>();
  const [focusedId, setFocusedId] = useState<string>();
  const [tab, setTab] = useState<string | null>('positions');
  const valuations = report.data?.valuations ?? [];
  const selectedPosition = positions.find(({ id }) => id === selectedId);
  const allocations = new Map(
    valuations.flatMap(({ allocation }) =>
      allocation.map(
        ({ positionId, weightPercentage }, index) => [positionId, { weight: weightPercentage, colorIndex: index % 6 }] as const
      )
    )
  );

  return {
    name: report.data?.name,
    report,
    positions,
    openPositionCount: report.isSuccess ? positions.length : undefined,
    valuations,
    allocations,
    highlight: { id: hoveredId ?? focusedId, onHover: setHoveredId, onFocus: setFocusedId },
    tab,
    setTab,
    selectedPosition,
    selectedWeight: selectedPosition ? allocations.get(selectedPosition.id)?.weight : undefined,
    openPosition: ({ id }: Position) => setSelectedId(id),
    closePosition: () => setSelectedId(undefined)
  };
}

function PortfolioSections({
  model,
  isMobile,
  portfolioId
}: {
  model: ReturnType<typeof usePortfolioView>;
  isMobile: boolean;
  portfolioId: string;
}) {
  const { t } = useLingui();
  const positions = (
    <PositionsView
      portfolioId={portfolioId}
      onOpenPosition={model.openPosition}
      allocations={model.allocations}
      highlight={model.highlight}
    />
  );
  const earnings = <EarningsOverview portfolioId={portfolioId} profit={model.report.data?.profitByCurrency ?? []} />;
  const trades = <TradesList portfolioId={portfolioId} headingId={isMobile ? undefined : 'portfolio-trades-title'} />;

  if (isMobile) {
    return (
      <Tabs
        value={model.tab}
        onChange={model.setTab}
        variant="unstyled"
        classNames={{ list: styles.tabs, tab: styles.tab, panel: styles.panel }}>
        <Tabs.List aria-label={t`Portfolio sections`} grow>
          <Tabs.Tab value="positions">
            <Trans>Positions</Trans>
          </Tabs.Tab>
          <Tabs.Tab value="earnings">
            <Trans>Earnings</Trans>
          </Tabs.Tab>
          <Tabs.Tab value="trades">
            <Trans>Trades</Trans>
          </Tabs.Tab>
        </Tabs.List>
        <Tabs.Panel value="positions">
          <div className={styles.mobilePositions}>
            <PortfolioAllocation
              valuations={model.valuations}
              positions={model.positions}
              onOpenPosition={model.openPosition}
              highlight={model.highlight}
            />
            {positions}
          </div>
        </Tabs.Panel>
        <Tabs.Panel value="earnings">{earnings}</Tabs.Panel>
        <Tabs.Panel value="trades">{trades}</Tabs.Panel>
      </Tabs>
    );
  }

  return (
    <div className={styles.sections}>
      <section aria-labelledby="portfolio-positions-title">
        <div className={styles.sectionHeading}>
          <h2 id="portfolio-positions-title">
            <Trans>Active positions</Trans>
          </h2>
          {model.openPositionCount != null && (
            <span>
              <Plural value={model.openPositionCount} one="# open position" other="# open positions" />
            </span>
          )}
          {!!model.openPositionCount && (
            <span className={styles.positionHint}>
              <Trans>Click a row for details</Trans>
            </span>
          )}
        </div>
        {positions}
      </section>
      <section aria-labelledby="portfolio-earnings-title">
        <h2 id="portfolio-earnings-title">
          <Trans>Earnings</Trans>
        </h2>
        {earnings}
      </section>
      <section aria-labelledby="portfolio-trades-title">{trades}</section>
    </div>
  );
}

function PortfolioMenu({ portfolioId, isMobile }: { portfolioId: string; isMobile: boolean }) {
  const { t } = useLingui();
  const [opened, archive] = useDisclosure();
  const [mobileMenuOpen, mobileMenu] = useDisclosure();
  const label = t`Portfolio actions`;
  const modal = <ArchivePortfolioModal opened={opened} close={archive.close} portfolioId={portfolioId} />;

  if (isMobile) {
    return (
      <>
        <ActionIcon variant="subtle" className={styles.menuButton} aria-label={label} aria-haspopup="dialog" onClick={mobileMenu.open}>
          <IconDots size={19} aria-hidden="true" />
        </ActionIcon>
        <ResponsiveOverlay opened={mobileMenuOpen} onClose={mobileMenu.close} title={label}>
          <Button
            fullWidth
            color="loss"
            variant="subtle"
            leftSection={<IconArchive size={16} />}
            onClick={() => {
              mobileMenu.close();
              archive.open();
            }}>
            <Trans>Archive portfolio</Trans>
          </Button>
        </ResponsiveOverlay>
        {modal}
      </>
    );
  }

  return (
    <>
      <Menu position="bottom-start">
        <Menu.Target>
          <ActionIcon variant="subtle" className={styles.menuButton} aria-label={label}>
            <IconDots size={19} aria-hidden="true" />
          </ActionIcon>
        </Menu.Target>
        <Menu.Dropdown>
          <Menu.Item color="loss" leftSection={<IconArchive size={16} />} onClick={archive.open}>
            <Trans>Archive portfolio</Trans>
          </Menu.Item>
        </Menu.Dropdown>
      </Menu>
      {modal}
    </>
  );
}

function PortfolioActions({ portfolioId }: { portfolioId: string }) {
  const { t } = useLingui();
  const openTrade = useTradeModalStore((state) => state.open);

  return (
    <fieldset className={styles.actions} aria-label={t`Portfolio trade actions`}>
      <Button leftSection={<IconPlus size={16} />} onClick={() => openTrade('Buy', undefined, portfolioId)}>
        <Trans comment="Button or filter for a purchase of an asset">Buy</Trans>
      </Button>
      <Button leftSection={<IconMinus size={16} />} variant="default" onClick={() => openTrade('Sell', undefined, portfolioId)}>
        <Trans comment="Button or filter for a sale of an asset">Sell</Trans>
      </Button>
    </fieldset>
  );
}
