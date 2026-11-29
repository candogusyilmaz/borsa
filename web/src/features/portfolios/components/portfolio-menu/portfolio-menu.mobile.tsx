import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Button } from '@mantine/core';
import { IconArchive, IconDots } from '@tabler/icons-react';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import styles from './portfolio-menu.module.css';

interface PortfolioMenuMobileProps {
  opened: boolean;
  onOpen: () => void;
  onClose: () => void;
  onArchive: () => void;
}

export function PortfolioMenuMobile({ opened, onOpen, onClose, onArchive }: PortfolioMenuMobileProps) {
  const { t } = useLingui();
  const label = t`Portfolio actions`;

  return (
    <>
      <ActionIcon variant="subtle" className={styles.menuButton} aria-label={label} aria-haspopup="dialog" onClick={onOpen}>
        <IconDots size={19} aria-hidden="true" />
      </ActionIcon>
      <ResponsiveOverlay opened={opened} onClose={onClose} title={label}>
        <Button
          fullWidth
          color="loss"
          variant="subtle"
          leftSection={<IconArchive size={16} />}
          onClick={() => {
            onClose();
            onArchive();
          }}>
          <Trans>Archive portfolio</Trans>
        </Button>
      </ResponsiveOverlay>
    </>
  );
}
