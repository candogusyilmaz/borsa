import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Group, Stack, Text, TextInput } from '@mantine/core';
import { useQueryClient } from '@tanstack/react-query';
import { type FormEvent, useState } from 'react';
import { parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import { invalidateInvestmentQueries } from '~/features/trades/invalidate-investment-queries';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { alerts } from '~/shared/feedback/alerts';

export function CreatePortfolioModal({ opened, close }: { opened: boolean; close: () => void }) {
  const { t } = useLingui();
  const [isPending, setIsPending] = useState(false);

  function handleClose() {
    if (isPending) return;
    close();
  }

  return (
    <ResponsiveOverlay
      opened={opened}
      onClose={handleClose}
      closeOnClickOutside={!isPending}
      closeOnEscape={!isPending}
      title={t`Create portfolio`}>
      {opened && <CreatePortfolioForm close={handleClose} onPendingChange={setIsPending} />}
    </ResponsiveOverlay>
  );
}

function CreatePortfolioForm({ close, onPendingChange }: { close: () => void; onPendingChange: (pending: boolean) => void }) {
  const { t } = useLingui();
  const client = useQueryClient();
  const [name, setName] = useState('');
  const [fieldError, setFieldError] = useState<string | null>(null);

  const mutation = $api.useMutation('post', '/api/portfolios', {
    onMutate: () => {
      onPendingChange(true);
    },
    onSuccess: (_data, variables) => {
      onPendingChange(false);
      close();
      const createdName = variables.body?.name ?? name.trim();
      alerts.success(t`Portfolio ${createdName} created successfully.`);
      void invalidateInvestmentQueries(client, true);
    },
    onError: () => {
      onPendingChange(false);
    }
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = name.trim();
    if (!trimmed) {
      setFieldError(t`Name is required`);
      return;
    }
    setFieldError(null);
    mutation.mutate({ body: { name: trimmed } });
  }

  const apiError = mutation.isError ? parseApiError(mutation.error) : null;
  const errorMessage = apiError?.detail ?? apiError?.title ?? (mutation.isError ? t`Could not create the portfolio. Try again.` : null);

  return (
    <form onSubmit={submit} noValidate>
      <Stack gap="md">
        <TextInput
          name="name"
          label={t`Portfolio name`}
          placeholder={t`e.g. Tech Fund`}
          value={name}
          onChange={(event) => {
            setName(event.currentTarget.value);
            if (fieldError) setFieldError(null);
          }}
          error={fieldError}
          withAsterisk
          required
          data-autofocus
          disabled={mutation.isPending}
        />
        {errorMessage && (
          <Text size="sm" c="var(--mantine-color-error)" role="alert">
            {errorMessage}
          </Text>
        )}
        <Group justify="flex-end">
          <Button type="button" variant="default" onClick={close} disabled={mutation.isPending}>
            <Trans>Cancel</Trans>
          </Button>
          <Button type="submit" loading={mutation.isPending}>
            <Trans>Create portfolio</Trans>
          </Button>
        </Group>
      </Stack>
    </form>
  );
}
