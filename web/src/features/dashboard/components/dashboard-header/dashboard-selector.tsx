import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Menu } from '@mantine/core';
import { IconCheck, IconChevronDown, IconPlus, IconTrendingUp } from '@tabler/icons-react';
import clsx from 'clsx';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import type { DashboardModel } from '../../hooks/use-dashboard-view';
import { useCreateNewDashboardModalStore } from '../../workflows/create-dashboard-modal';
import mobileStyles from './dashboard-header.mobile.module.css';
import styles from './dashboard-header.module.css';

interface DashboardSelectorProps {
  model: DashboardModel;
  opened: boolean;
  picker: { open: () => void; close: () => void; set: (value: boolean) => void };
}

function useDashboardSelector({ model, opened, picker }: DashboardSelectorProps) {
  const { t } = useLingui();
  const openCreate = useCreateNewDashboardModalStore((store) => store.open);
  const fallback = t`Dashboard`;
  const title = model.selected?.name || fallback;

  function create() {
    picker.close();
    openCreate();
  }

  function select(id?: string) {
    model.setSelectedId(id);
    picker.close();
  }

  return {
    dashboards: model.dashboards,
    selectedId: model.selected?.id,
    fallback,
    title,
    opened,
    picker,
    create,
    select
  };
}

export function DashboardSelectorMobile(props: DashboardSelectorProps) {
  const { t } = useLingui();
  const selector = useDashboardSelector(props);

  return (
    <>
      <h1 className={styles.title}>
        <button
          type="button"
          className={clsx(styles.titleButton, mobileStyles.titleButton)}
          onClick={selector.picker.open}
          aria-haspopup="dialog"
          aria-expanded={selector.opened}
          title={selector.title}>
          <span className={mobileStyles.titleMark} aria-hidden="true">
            <IconTrendingUp size={14} stroke={2} />
          </span>
          <span className={mobileStyles.titleText}>{selector.title}</span>
          <IconChevronDown size={16} stroke={1.75} aria-hidden="true" />
        </button>
      </h1>
      <ResponsiveOverlay opened={selector.opened} onClose={selector.picker.close} title={t`Dashboards`}>
        {selector.dashboards.length > 0 && (
          <ul className={mobileStyles.picker}>
            {selector.dashboards.map(({ id, name }) => (
              <li key={id}>
                <button type="button" aria-current={id === selector.selectedId || undefined} onClick={() => selector.select(id)}>
                  {name || selector.fallback}
                  {id === selector.selectedId && <IconCheck size={16} aria-hidden="true" />}
                </button>
              </li>
            ))}
          </ul>
        )}
        <Button fullWidth variant="default" leftSection={<IconPlus size={16} aria-hidden="true" />} onClick={selector.create}>
          <Trans>New dashboard</Trans>
        </Button>
      </ResponsiveOverlay>
    </>
  );
}

export function DashboardSelectorDesktop(props: DashboardSelectorProps) {
  const selector = useDashboardSelector(props);

  return (
    <h1 className={styles.title}>
      <Menu opened={selector.opened} onChange={selector.picker.set} position="bottom-start" width={288} radius="md">
        <Menu.Target>
          <button type="button" className={styles.titleButton}>
            <span>{selector.title}</span>
            <IconChevronDown size={16} stroke={1.75} aria-hidden="true" />
          </button>
        </Menu.Target>
        <Menu.Dropdown>
          {selector.dashboards.length > 0 && (
            <Menu.Label>
              <Trans>Dashboards</Trans>
            </Menu.Label>
          )}
          {selector.dashboards.map(({ id, name }) => (
            <Menu.Item
              key={id}
              onClick={() => selector.select(id)}
              aria-current={id === selector.selectedId || undefined}
              rightSection={id === selector.selectedId && <IconCheck size={16} aria-hidden="true" />}>
              {name || selector.fallback}
            </Menu.Item>
          ))}
          {selector.dashboards.length > 0 && <Menu.Divider />}
          <Menu.Item leftSection={<IconPlus size={16} aria-hidden="true" />} onClick={selector.create}>
            <Trans>New dashboard</Trans>
          </Menu.Item>
        </Menu.Dropdown>
      </Menu>
    </h1>
  );
}
