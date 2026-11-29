import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Button, Group, Menu } from '@mantine/core';
import { IconDots, IconTrash } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { $api } from '~/api/openapi';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';

export function DashboardOptions({ onRequestDelete }: { onRequestDelete: () => void }) {
  const { t } = useLingui();

  return (
    <Menu position="bottom-start" radius="md">
      <Menu.Target>
        <ActionIcon variant="subtle" color="gray" aria-label={t`Dashboard options`}>
          <IconDots size={17} aria-hidden="true" />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item color="loss" leftSection={<IconTrash size={15} />} onClick={onRequestDelete}>
          <Trans>Delete dashboard</Trans>
        </Menu.Item>
      </Menu.Dropdown>
    </Menu>
  );
}

export function DeleteDashboardDialog({
  dashboardId,
  name,
  opened,
  onClose
}: {
  dashboardId: string;
  name: string;
  opened: boolean;
  onClose: () => void;
}) {
  const { t } = useLingui();
  const client = useQueryClient();
  const deletion = $api.useMutation('delete', '/api/dashboards/{dashboardId}', {
    onSuccess: async () => {
      await client.invalidateQueries({ queryKey: ['get', '/api/dashboards'] });
      onClose();
    }
  });

  function handleClose() {
    if (deletion.isPending) return;
    deletion.reset();
    onClose();
  }

  return (
    <ResponsiveOverlay opened={opened} onClose={handleClose} closeOnClickOutside={!deletion.isPending} title={t`Delete dashboard`}>
      <p>
        <Trans>Delete the “{name}” dashboard? Its portfolios and trades will be kept.</Trans>
      </p>
      {deletion.isError && (
        <p role="alert">
          <Trans>Could not delete the dashboard. Try again.</Trans>
        </p>
      )}
      <Group justify="flex-end">
        <Button variant="default" onClick={handleClose} disabled={deletion.isPending}>
          <Trans>Cancel</Trans>
        </Button>
        <Button color="loss" loading={deletion.isPending} onClick={() => deletion.mutate({ params: { path: { dashboardId } } })}>
          <Trans>Delete dashboard</Trans>
        </Button>
      </Group>
    </ResponsiveOverlay>
  );
}
