import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Group, Stack, Text, TextInput } from '@mantine/core';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import { type FormEvent, useState } from 'react';
import { parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import { invalidateInvestmentQueries } from '~/features/trades/invalidate-investment-queries';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { usePortfolioName } from '../../hooks/use-portfolio-name';

export function ArchivePortfolioModal({
  opened,
  close,
  portfolioId,
  portfolioName
}: {
  opened: boolean;
  close: () => void;
  portfolioId: string;
  portfolioName?: string;
}) {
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
      title={t`Archive portfolio`}>
      {opened && <ArchiveForm close={handleClose} portfolioId={portfolioId} portfolioName={portfolioName} onPendingChange={setIsPending} />}
    </ResponsiveOverlay>
  );
}

function ArchiveForm({
  close,
  portfolioId,
  portfolioName,
  onPendingChange
}: {
  close: () => void;
  portfolioId: string;
  portfolioName?: string;
  onPendingChange: (pending: boolean) => void;
}) {
  const { t } = useLingui();
  const client = useQueryClient();
  const navigate = useNavigate();
  const fallbackName = usePortfolioName(portfolioId);
  const name = portfolioName ?? fallbackName;
  const [text, setText] = useState('');
  const confirmed = text.trim() === 'ARCHIVE';

  const mutation = $api.useMutation('post', '/api/portfolios/{portfolioId}/archive', {
    onMutate: () => {
      onPendingChange(true);
    },
    onSuccess: async () => {
      onPendingChange(false);
      close();
      await navigate({ to: '/dashboard' });
      await invalidateInvestmentQueries(client, true);
    },
    onError: () => {
      onPendingChange(false);
    }
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!confirmed || mutation.isPending) return;
    mutation.mutate({ params: { path: { portfolioId } } });
  }

  const apiError = mutation.isError ? parseApiError(mutation.error) : null;
  const errorMessage = apiError?.detail ?? apiError?.title ?? (mutation.isError ? t`Could not archive the portfolio. Try again.` : null);

  return (
    <form onSubmit={submit}>
      <Stack gap="md">
        <Text size="sm">
          {name ? (
            <Trans>Archiving {name} hides it from active portfolios and keeps its trades.</Trans>
          ) : (
            <Trans>Archiving this portfolio hides it from active portfolios and keeps its trades.</Trans>
          )}
        </Text>
        <TextInput
          label={t({ comment: 'ARCHIVE is a literal confirmation code. Keep that word unchanged.', message: 'Type ARCHIVE to confirm' })}
          value={text}
          onChange={(event) => setText(event.currentTarget.value)}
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
          <Button type="submit" color="loss" disabled={!confirmed} loading={mutation.isPending}>
            <Trans>Archive portfolio</Trans>
          </Button>
        </Group>
      </Stack>
    </form>
  );
}
