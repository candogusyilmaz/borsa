import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Checkbox, Group, Select, SimpleGrid, Skeleton, Stack, Text, TextInput } from '@mantine/core';
import { useForm } from '@mantine/form';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { create } from 'zustand';
import { applyFormApiErrors, parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { alerts } from '~/shared/feedback/alerts';
import { APP_LAYERS } from '~/theme/tokens';

interface CreateNewDashboardModalState {
  opened: boolean;
  sessionId: number;

  // Actions
  open: () => void;
  close: () => void;
}

export const useCreateNewDashboardModalStore = create<CreateNewDashboardModalState>((set) => ({
  // Initial state
  opened: false,
  sessionId: 0,

  // Actions
  open: () => set((state) => ({ opened: true, sessionId: state.sessionId + 1 })),
  close: () => set({ opened: false })
}));

export function CreateNewDashboardModal() {
  const { t } = useLingui();
  const { opened, sessionId, close } = useCreateNewDashboardModalStore();
  const [isPending, setIsPending] = useState(false);

  function handleClose() {
    if (isPending) return;
    close();
  }

  return (
    <ResponsiveOverlay
      title={t`New dashboard`}
      opened={opened}
      onClose={handleClose}
      closeOnClickOutside={!isPending}
      closeOnEscape={!isPending}>
      <CreateNewDashboardForm key={sessionId} onPendingChange={setIsPending} />
    </ResponsiveOverlay>
  );
}

function CreateNewDashboardForm({ onPendingChange }: { onPendingChange: (pending: boolean) => void }) {
  const { t } = useLingui();
  const { close } = useCreateNewDashboardModalStore();
  const currenciesQuery = $api.useQuery('get', '/api/currencies');
  const portfoliosQuery = $api.useQuery(
    'get',
    '/api/portfolios',
    {},
    {
      select: (result) => result.map((p) => ({ label: p.name, value: p.id?.toString() }))
    }
  );

  const client = useQueryClient();

  const form = useForm({
    mode: 'controlled',
    initialValues: {
      name: '',
      currencyId: null as string | null,
      portfolioIds: [] as string[]
    },
    validate(values) {
      const trimmedName = values.name.trim();
      return {
        name: !trimmedName ? t`Name is required` : trimmedName.length < 3 ? t`Name must be at least 3 characters` : null,
        currencyId: values.currencyId ? null : t`Currency is required`,
        portfolioIds: values.portfolioIds.length > 0 ? null : t`At least one portfolio is required`
      };
    },
    transformValues(values) {
      return {
        name: values.name.trim(),
        currencyId: values.currencyId!,
        portfolioIds: values.portfolioIds
      };
    }
  });

  const mutation = $api.useMutation('post', '/api/dashboards', {
    onMutate: () => {
      onPendingChange(true);
    },
    onSuccess: (_data, variables) => {
      onPendingChange(false);
      close();
      const dashboardName = variables.body?.name ?? form.getValues().name.trim();
      alerts.success(t`Dashboard ${dashboardName} created successfully.`);
      client.invalidateQueries({
        queryKey: ['get', '/api/dashboards']
      });
    },
    onError: (error) => {
      onPendingChange(false);
      if (!applyFormApiErrors(error, (field, message) => form.setFieldError(field, message))) {
        const { detail, title } = parseApiError(error);
        alerts.error(detail ?? title ?? t`Could not create the dashboard. Try again.`);
      }
    }
  });

  const handleFormSubmit = form.onSubmit((values) => {
    mutation.mutate({ body: values });
  });

  const portfolios = portfoliosQuery.data ?? [];
  const canSubmit = !currenciesQuery.isPending && !portfoliosQuery.isPending && portfolios.length > 0;

  return (
    <form onSubmit={handleFormSubmit}>
      <Stack gap="md">
        <TextInput
          label={t`Dashboard name`}
          placeholder={t`Enter dashboard name`}
          data-autofocus
          disabled={mutation.isPending}
          withAsterisk
          {...form.getInputProps('name')}
        />

        {currenciesQuery.isError ? (
          <InlineState
            error
            action={
              <Button
                type="button"
                variant="default"
                size="xs"
                loading={currenciesQuery.isFetching}
                onClick={() => void currenciesQuery.refetch()}>
                <Trans>Try again</Trans>
              </Button>
            }>
            <Trans>Could not load currencies.</Trans>
          </InlineState>
        ) : (
          <Select
            label={t`Currency`}
            placeholder={currenciesQuery.isPending ? t`Loading…` : t`Select currency`}
            data={currenciesQuery.data ?? []}
            comboboxProps={{ zIndex: APP_LAYERS.dialogPicker }}
            disabled={mutation.isPending || currenciesQuery.isPending}
            withAsterisk
            {...form.getInputProps('currencyId')}
          />
        )}

        <Checkbox.Group label={t`Portfolios`} withAsterisk {...form.getInputProps('portfolioIds')} styles={{ error: { marginTop: 8 } }}>
          {portfoliosQuery.isPending ? (
            <SimpleGrid mt="xs" cols={{ base: 1, xs: 2 }} spacing="sm" role="status" aria-label={t`Loading portfolios`}>
              <Skeleton h={24} />
              <Skeleton h={24} />
            </SimpleGrid>
          ) : portfoliosQuery.isError ? (
            <InlineState
              error
              action={
                <Button
                  type="button"
                  variant="default"
                  size="xs"
                  loading={portfoliosQuery.isFetching}
                  onClick={() => void portfoliosQuery.refetch()}>
                  <Trans>Try again</Trans>
                </Button>
              }>
              <Trans>Could not load portfolios.</Trans>
            </InlineState>
          ) : portfolios.length === 0 ? (
            <Text size="sm" c="dimmed" mt="xs">
              <Trans>Create a portfolio first to link it to a dashboard.</Trans>
            </Text>
          ) : (
            <SimpleGrid mt="xs" cols={{ base: 1, xs: 2 }} spacing="sm">
              {portfolios.map((portfolio) => (
                <Checkbox key={portfolio.value} value={portfolio.value} label={portfolio.label} disabled={mutation.isPending} />
              ))}
            </SimpleGrid>
          )}
        </Checkbox.Group>

        <Group justify="flex-end" mt="xs">
          <Button type="button" variant="default" onClick={close} disabled={mutation.isPending}>
            <Trans>Cancel</Trans>
          </Button>

          <Button type="submit" loading={mutation.isPending} disabled={!canSubmit}>
            <Trans>Create dashboard</Trans>
          </Button>
        </Group>
      </Stack>
    </form>
  );
}
