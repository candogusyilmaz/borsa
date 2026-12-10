import { Drawer } from '@mantine/core';
import type { ReactNode } from 'react';
import styles from './trade-modal.module.css';

interface TradeModalShellProps {
  opened: boolean;
  onClose: () => void;
  closeDisabled?: boolean;
  title: ReactNode;
  children: ReactNode;
}

export function TradeModalMobile({ opened, onClose, closeDisabled, title, children }: TradeModalShellProps) {
  return (
    <Drawer.Root
      opened={opened}
      onClose={onClose}
      closeOnClickOutside={!closeDisabled}
      closeOnEscape={!closeDisabled}
      position="bottom"
      size="auto"
      transitionProps={{ transition: 'slide-up', duration: 230, timingFunction: 'cubic-bezier(0.22, 1, 0.36, 1)' }}
      classNames={{
        root: styles.scope,
        overlay: styles.mobileOverlay,
        content: styles.mobileContent,
        body: styles.body
      }}>
      <Drawer.Overlay />
      <Drawer.Content>
        <Drawer.Title className={styles.visuallyHidden}>{title}</Drawer.Title>
        <div className={styles.handleWrap} aria-hidden="true">
          <div className={styles.handleBar} />
        </div>
        <Drawer.Body>{children}</Drawer.Body>
      </Drawer.Content>
    </Drawer.Root>
  );
}
