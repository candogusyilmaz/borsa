import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Button, Group, Menu, Stack, Text } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconDots, IconTrash } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { useLockedIsMobile } from '~/shared/hooks/use-is-mobile';

export function DashboardOptions({ onRequestDelete }: { onRequestDelete: () => void }) {
  const { t } = useLingui();
  const [opened, menu] = useDisclosure();
  const isMobile = useLockedIsMobile(opened);

  if (isMobile) {
    return (
      <>
        <ActionIcon
          variant="subtle"
          color="gray"
          aria-label={t`Dashboard options`}
          aria-haspopup="dialog"
          aria-expanded={opened}
          onClick={menu.open}>
          <IconDots size={18} aria-hidden="true" />
        </ActionIcon>
        <ResponsiveOverlay opened={opened} onClose={menu.close} title={t`Dashboard options`}>
          <Button
            justify="start"
            fullWidth
            variant="subtle"
            color="loss"
            leftSection={<IconTrash size={16} aria-hidden="true" />}
            onClick={() => {
              menu.close();
              onRequestDelete();
            }}>
            <Trans>Delete dashboard</Trans>
          </Button>
        </ResponsiveOverlay>
      </>
    );
  }

  return (
    <Menu opened={opened} onChange={menu.set} position="bottom-start" radius="md">
      <Menu.Target>
        <ActionIcon variant="subtle" color="gray" aria-label={t`Dashboard options`}>
          <IconDots size={18} aria-hidden="true" />
        </ActionIcon>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Item color="loss" leftSection={<IconTrash size={16} aria-hidden="true" />} onClick={onRequestDelete}>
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
  onClose,
  onDeleted
}: {
  dashboardId: string;
  name: string;
  opened: boolean;
  onClose: () => void;
  onDeleted?: () => void;
}) {
  const { t } = useLingui();
  const client = useQueryClient();
  const deletion = $api.useMutation('delete', '/api/dashboards/{dashboardId}', {
    onSuccess: async () => {
      onClose();
      onDeleted?.();
      await client.invalidateQueries({ queryKey: ['get', '/api/dashboards'] });
    }
  });

  function handleClose() {
    if (deletion.isPending) return;
    deletion.reset();
    onClose();
  }

  const errorMessage = deletion.isError ? (parseApiError(deletion.error).detail ?? t`Could not delete the dashboard. Try again.`) : null;

  return (
    <ResponsiveOverlay
      opened={opened}
      onClose={handleClose}
      closeOnClickOutside={!deletion.isPending}
      closeOnEscape={!deletion.isPending}
      title={t`Delete dashboard`}>
      <Stack gap="md">
        <Text size="sm">
          <Trans>Delete the “{name}” dashboard? Its portfolios and trades will be kept.</Trans>
        </Text>
        {errorMessage && (
          <Text size="sm" c="var(--mantine-color-error)" role="alert">
            {errorMessage}
          </Text>
        )}
        <Group justify="flex-end">
          <Button type="button" variant="default" onClick={handleClose} disabled={deletion.isPending}>
            <Trans>Cancel</Trans>
          </Button>
          <Button
            type="button"
            color="loss"
            loading={deletion.isPending}
            onClick={() => deletion.mutate({ params: { path: { dashboardId } } })}>
            <Trans>Delete dashboard</Trans>
          </Button>
        </Group>
      </Stack>
    </ResponsiveOverlay>
  );
}
