import { Plural, useLingui } from '@lingui/react/macro';
import { Button } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconSearch } from '@tabler/icons-react';
import type { PositionsModel } from '~/features/positions/hooks/use-positions-view';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { type PositionAppearance, PositionPagination, PositionsState, PositionsViewSearch } from './position-cells';
import { PositionList } from './position-list';
import styles from './positions-view.module.css';

interface PositionsViewVariantProps extends PositionAppearance {
  model: PositionsModel;
  showPortfolio: boolean;
}

export function PositionsViewMobile({ model, showPortfolio, allocations, highlight }: PositionsViewVariantProps) {
  const { t } = useLingui();
  const [opened, filter] = useDisclosure();

  return (
    <div className={styles.view}>
      <Button
        variant="default"
        leftSection={<IconSearch size={16} aria-hidden="true" />}
        className={styles.mobileSearch}
        classNames={{ label: styles.mobileSearchLabel }}
        onClick={filter.open}
        aria-haspopup="dialog"
        aria-expanded={opened}>
        {model.search ? t`Search · ${model.search}` : t`Search positions`}
      </Button>
      <ResponsiveOverlay opened={opened} onClose={filter.close} title={t`Search positions`}>
        <PositionsViewSearch model={model} autoFocus className={styles.sheetSearch} />
        <Button fullWidth mt="md" onClick={filter.close}>
          <Plural value={model.filteredCount} one="Show # position" other="Show # positions" />
        </Button>
      </ResponsiveOverlay>
      <PositionsState model={model}>
        <PositionList
          positions={model.positions}
          select={model.select}
          showPortfolio={showPortfolio}
          allocations={allocations}
          highlight={highlight}
        />
      </PositionsState>
      <PositionPagination model={model} />
    </div>
  );
}
