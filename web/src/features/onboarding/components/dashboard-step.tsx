import { Plural, Trans, useLingui } from '@lingui/react/macro';
import { Button, Radio, Skeleton, Stack, Text, TextInput, Title } from '@mantine/core';
import { IconCheck, IconLayoutDashboard } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';
import type React from 'react';
import { useId, useState } from 'react';
import { parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import { InlineState } from '~/shared/components/inline-state/inline-state';
import { alerts } from '~/shared/feedback/alerts';
import { getCurrencyInfo } from '~/shared/format/currency';
import { useLocale } from '~/shared/i18n/locale-context';
import { sleep } from '~/shared/utils/sleep';
import classes from '../pages/onboarding.module.css';
import type { OnboardingRequest } from '../types';

interface DashboardStepProps {
  onBack: () => void;
  onboardingRequest: OnboardingRequest;
  setOnboardingRequest: React.Dispatch<React.SetStateAction<OnboardingRequest>>;
}

export function DashboardStep({ onboardingRequest, setOnboardingRequest, onBack }: DashboardStepProps) {
  const { t } = useLingui();
  const currencyLabelId = useId();
  const { formatLocale, language } = useLocale();
  const currenciesQuery = $api.useQuery(
    'get',
    '/api/currencies',
    {},
    {
      select: (v) => v.map((c) => getCurrencyInfo(c.label.split(' - ')[0]?.trim() || c.value, language, formatLocale))
    }
  );
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [name, setName] = useState<string>(onboardingRequest.dashboard.name);
  const [currency, setCurrency] = useState<string>(onboardingRequest.dashboard.currency || 'USD');

  const mutation = $api.useMutation('post', '/api/onboarding/complete', {
    onSuccess: async () => {
      await queryClient.invalidateQueries();
      await sleep(1);
      await navigate({ to: '/dashboard' });
    },
    onError: (error) => {
      const { detail, title } = parseApiError(error);
      alerts.error(detail ?? title ?? t`Could not complete setup. Please try again.`);
    }
  });

  const handleBack = () => {
    setOnboardingRequest((prev) => ({
      ...prev,
      dashboard: {
        name,
        currency
      }
    }));
    onBack();
  };

  const trimmedName = name.trim();
  const hasCurrencies = (currenciesQuery.data?.length ?? 0) > 0;
  const canSubmit = trimmedName.length > 0 && currency.length > 0 && hasCurrencies;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!canSubmit || mutation.isPending) return;

    mutation.mutate({
      body: {
        portfolio: {
          color: onboardingRequest.portfolio.color,
          portfolioName: onboardingRequest.portfolio.name
        },
        currencyCode: currency,
        dashboardName: trimmedName
      }
    });
  };

  return (
    <Stack gap="lg">
      <Stack gap={4} ta="center">
        <Title order={1} className={classes.stepTitle}>
          <Trans>Dashboard View</Trans>
        </Title>
        <Text c="dimmed" fz="sm">
          <Trans>Create an aggregate view for your portfolios.</Trans>
        </Text>
      </Stack>

      <form onSubmit={handleSubmit}>
        <Stack gap="lg">
          <TextInput
            name="name"
            size="md"
            label={t`Dashboard name`}
            placeholder={t`e.g. My Investments`}
            leftSection={<IconLayoutDashboard size={18} stroke={1.75} aria-hidden="true" />}
            value={name}
            onChange={(e) => setName(e.currentTarget.value)}
            disabled={mutation.isPending}
            required
          />

          <Stack gap={8}>
            <span id={currencyLabelId} className={classes.fieldLabel}>
              <Trans>Reporting Currency</Trans>
            </span>

            {currenciesQuery.isPending ? (
              <output className={classes.currencyGrid} aria-label={t`Loading currencies`}>
                <Skeleton h={56} radius="md" />
                <Skeleton h={56} radius="md" />
                <Skeleton h={56} radius="md" />
              </output>
            ) : currenciesQuery.isError ? (
              <InlineState
                className={classes.currencyState}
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
              <Radio.Group
                value={currency}
                onChange={setCurrency}
                aria-labelledby={currencyLabelId}
                classNames={{ root: classes.currencyRadioRoot }}>
                <div className={classes.currencyGrid}>
                  {currenciesQuery.data?.map((item) => {
                    const code = item.currency ?? '';
                    const symbol = item.symbol ?? code;
                    return (
                      <Radio.Card key={code} radius="md" value={code} disabled={mutation.isPending}>
                        <div className={classes.currencyCardContent}>
                          <span className={classes.currencySymbol} data-long={symbol.length > 1 || undefined}>
                            {symbol}
                          </span>
                          <div className={classes.currencyMeta}>
                            <span className={classes.currencyCode}>{code}</span>
                            <span className={classes.currencyName}>{item.name}</span>
                          </div>
                        </div>
                      </Radio.Card>
                    );
                  })}
                </div>
              </Radio.Group>
            )}
          </Stack>

          <Stack gap={8}>
            <span className={classes.fieldLabel}>
              <Trans>Linked Portfolios</Trans>
            </span>
            <div className={classes.linkedCard}>
              <span className={classes.linkedSwatch} style={{ backgroundColor: onboardingRequest.portfolio.color }} aria-hidden="true" />
              <div className={classes.linkedMeta}>
                <span className={classes.linkedName}>{onboardingRequest.portfolio.name}</span>
                <span className={classes.linkedCount}>
                  <Plural value={0} one="# position" other="# positions" />
                </span>
              </div>
              <span className={classes.linkedBadge} style={{ backgroundColor: onboardingRequest.portfolio.color }} aria-hidden="true">
                <IconCheck size={14} stroke={2.5} />
              </span>
            </div>
          </Stack>

          <div className={classes.stepActions}>
            <Button
              className={classes.backAction}
              type="button"
              size="md"
              radius="sm"
              variant="default"
              disabled={mutation.isPending}
              onClick={handleBack}>
              <Trans comment="Move to the previous onboarding step">Back</Trans>
            </Button>
            <Button className={classes.launchAction} type="submit" size="md" radius="sm" loading={mutation.isPending} disabled={!canSubmit}>
              <Trans>Launch Workspace</Trans>
            </Button>
          </div>
        </Stack>
      </form>
    </Stack>
  );
}
