import { Modal } from '@mantine/core';
import type { ReactNode } from 'react';
import styles from './trade-modal.module.css';

interface TradeModalShellProps {
  opened: boolean;
  onClose: () => void;
  closeDisabled?: boolean;
  title: ReactNode;
  children: ReactNode;
}

export function TradeModalDesktop({ opened, onClose, closeDisabled, title, children }: TradeModalShellProps) {
  return (
    <Modal.Root
      opened={opened}
      onClose={onClose}
      closeOnClickOutside={!closeDisabled}
      closeOnEscape={!closeDisabled}
      centered
      size={396}
      transitionProps={{ transition: 'pop', duration: 170, timingFunction: 'cubic-bezier(0.2, 0.8, 0.2, 1)' }}
      classNames={{
        root: styles.scope,
        overlay: styles.desktopOverlay,
        content: styles.desktopContent,
        body: styles.body
      }}>
      <Modal.Overlay />
      <Modal.Content>
        <Modal.Title className={styles.visuallyHidden}>{title}</Modal.Title>
        <Modal.Body>{children}</Modal.Body>
      </Modal.Content>
    </Modal.Root>
  );
}
