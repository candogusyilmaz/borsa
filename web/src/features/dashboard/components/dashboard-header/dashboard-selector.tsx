import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Menu } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconCheck, IconChevronDown, IconPlus, IconTrendingUp } from '@tabler/icons-react';
import clsx from 'clsx';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import type { DashboardModel } from '../../hooks/use-dashboard-view';
import { useCreateNewDashboardModalStore } from '../../workflows/create-dashboard-modal';
import mobileStyles from './dashboard-header.mobile.module.css';
import styles from './dashboard-header.module.css';

function useDashboardSelector(model: DashboardModel) {
  const { t } = useLingui();
  const openCreate = useCreateNewDashboardModalStore((store) => store.open);
  const [opened, picker] = useDisclosure();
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

export function DashboardSelectorMobile({ model }: { model: DashboardModel }) {
  const { t } = useLingui();
  const selector = useDashboardSelector(model);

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
            <IconTrendingUp size={14} stroke={2.25} />
          </span>
          <span className={mobileStyles.titleText}>{selector.title}</span>
          <IconChevronDown size={16} stroke={1.6} aria-hidden="true" />
        </button>
      </h1>
      <ResponsiveOverlay opened={selector.opened} onClose={selector.picker.close} title={t`Dashboards`}>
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
        <Button fullWidth radius="xl" leftSection={<IconPlus size={16} />} onClick={selector.create}>
          <Trans>New dashboard</Trans>
        </Button>
      </ResponsiveOverlay>
    </>
  );
}

export function DashboardSelectorDesktop({ model }: { model: DashboardModel }) {
  const selector = useDashboardSelector(model);

  return (
    <h1 className={styles.title}>
      <Menu opened={selector.opened} onChange={selector.picker.set} position="bottom-start" width={288} radius="lg">
        <Menu.Target>
          <button type="button" className={styles.titleButton}>
            <span>{selector.title}</span>
            <IconChevronDown size={16} stroke={1.6} aria-hidden="true" />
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
          <Menu.Item leftSection={<IconPlus size={16} />} onClick={selector.create}>
            <Trans>New dashboard</Trans>
          </Menu.Item>
        </Menu.Dropdown>
      </Menu>
    </h1>
  );
}
