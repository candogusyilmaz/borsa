import { useLingui } from '@lingui/react/macro';
import { Drawer, type DrawerStylesNames, type MantineSize, Modal } from '@mantine/core';
import clsx from 'clsx';
import type { ReactNode } from 'react';
import { useLockedIsMobile } from '~/shared/hooks/use-is-mobile';
import styles from './responsive-overlay.module.css';

interface ResponsiveOverlayProps {
  children: ReactNode;
  title: ReactNode;
  opened: boolean;
  onClose: () => void;
  desktop?: 'drawer' | 'modal';
  closeOnClickOutside?: boolean;
  closeOnEscape?: boolean;
  size?: MantineSize | string | number;
  drawerClassNames?: Partial<Record<DrawerStylesNames, string>>;
  sheetClassNames?: Partial<Record<DrawerStylesNames, string>>;
}

export function ResponsiveOverlay({
  children,
  desktop = 'modal',
  size,
  drawerClassNames,
  sheetClassNames,
  ...props
}: ResponsiveOverlayProps) {
  const { t } = useLingui();
  const closeButtonProps = { 'aria-label': t`Close` };
  const isMobile = useLockedIsMobile(props.opened);

  if (isMobile) {
    return (
      <Drawer
        {...props}
        closeButtonProps={closeButtonProps}
        position="bottom"
        size="auto"
        classNames={{
          ...drawerClassNames,
          ...sheetClassNames,
          content: clsx(styles.sheet, drawerClassNames?.content, sheetClassNames?.content),
          header: clsx(styles.sheetHeader, drawerClassNames?.header, sheetClassNames?.header),
          title: clsx(drawerClassNames?.title, sheetClassNames?.title),
          close: clsx(drawerClassNames?.close, sheetClassNames?.close),
          body: clsx(styles.sheetBody, drawerClassNames?.body, sheetClassNames?.body),
          overlay: clsx(drawerClassNames?.overlay, sheetClassNames?.overlay)
        }}>
        {children}
      </Drawer>
    );
  }

  if (desktop === 'drawer') {
    return (
      <Drawer
        {...props}
        closeButtonProps={closeButtonProps}
        position="right"
        size={size ?? 'lg'}
        classNames={{ ...drawerClassNames, header: clsx(styles.drawerHeader, drawerClassNames?.header) }}>
        {children}
      </Drawer>
    );
  }

  return (
    <Modal {...props} closeButtonProps={closeButtonProps} centered size={size}>
      {children}
    </Modal>
  );
}
