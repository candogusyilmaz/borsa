import { msg } from '@lingui/core/macro';
import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Stack, Text, TextInput, Title } from '@mantine/core';
import { IconCheck, IconFolder } from '@tabler/icons-react';
import type React from 'react';
import { useId, useState } from 'react';
import classes from '../pages/onboarding.module.css';
import type { OnboardingRequest } from '../types';

interface PortfolioStepProps {
  onNext: () => void;
  onboardingRequest: OnboardingRequest;
  setOnboardingRequest: React.Dispatch<React.SetStateAction<OnboardingRequest>>;
}

const COLORS = [
  { name: msg`Blue`, hex: '#3b82f6' },
  { name: msg`Purple`, hex: '#a855f7' },
  { name: msg`Emerald`, hex: '#10b981' },
  { name: msg`Amber`, hex: '#f59e0b' },
  { name: msg`Rose`, hex: '#f43f5e' },
  { name: msg`Slate`, hex: '#475569' }
] as const;

export const DEFAULT_PORTFOLIO_COLOR = COLORS[0].hex;

export function PortfolioStep({ onboardingRequest, setOnboardingRequest, onNext }: PortfolioStepProps) {
  const { t } = useLingui();
  const colorLabelId = useId();
  const [name, setName] = useState<string>(onboardingRequest.portfolio.name);
  const [color, setColor] = useState<string>(onboardingRequest.portfolio.color || DEFAULT_PORTFOLIO_COLOR);

  const trimmedName = name.trim();
  const isValid = trimmedName.length > 0 && color.trim().length > 0;

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValid) return;

    setOnboardingRequest((prev) => ({
      ...prev,
      portfolio: {
        name: trimmedName,
        color,
        currency: prev.portfolio.currency ?? onboardingRequest.portfolio.currency ?? 'TRY'
      }
    }));

    onNext();
  };

  return (
    <Stack gap="lg">
      <Stack gap={4} ta="center">
        <Title order={1} className={classes.stepTitle}>
          <Trans>Portfolio Settings</Trans>
        </Title>
        <Text c="dimmed" fz="sm">
          <Trans>Give your new portfolio a name and a visual brand.</Trans>
        </Text>
      </Stack>

      <form onSubmit={handleSubmit}>
        <Stack gap="lg">
          <TextInput
            name="name"
            size="md"
            label={t`Portfolio name`}
            placeholder={t`e.g. Tech Fund`}
            leftSection={<IconFolder size={18} stroke={1.75} aria-hidden="true" />}
            value={name}
            onChange={(e) => setName(e.currentTarget.value)}
            required
          />

          <Stack gap={8}>
            <div className={classes.fieldHeader}>
              <span id={colorLabelId} className={classes.fieldLabel}>
                <Trans>Theme color</Trans>
              </span>
              <span className={classes.fieldMeta}>
                <Trans>Visual Identity</Trans>
              </span>
            </div>
            <fieldset className={classes.swatchGrid} aria-labelledby={colorLabelId}>
              {COLORS.map((s) => {
                const isSelected = color === s.hex;

                return (
                  <button
                    type="button"
                    key={s.hex}
                    className={classes.swatch}
                    onClick={() => setColor(s.hex)}
                    aria-label={t(s.name)}
                    aria-pressed={isSelected}
                    data-selected={isSelected || undefined}
                    style={{ backgroundColor: s.hex }}>
                    {isSelected && (
                      <span className={classes.swatchCheck} aria-hidden="true">
                        <IconCheck size={16} stroke={2.5} />
                      </span>
                    )}
                  </button>
                );
              })}
            </fieldset>
          </Stack>

          <Button type="submit" size="md" radius="sm" fullWidth disabled={!isValid}>
            <Trans>Define Portfolio</Trans>
          </Button>
        </Stack>
      </form>
    </Stack>
  );
}
