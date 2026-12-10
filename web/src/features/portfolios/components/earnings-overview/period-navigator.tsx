import { useLingui } from '@lingui/react/macro';
import { ActionIcon, Group, Text } from '@mantine/core';
import { IconChevronLeft, IconChevronRight } from '@tabler/icons-react';

export function PeriodNavigator({
  label,
  onPrev,
  onNext,
  canPrev,
  canNext
}: {
  label: string;
  onPrev: () => void;
  onNext: () => void;
  canPrev: boolean;
  canNext: boolean;
}) {
  const { t } = useLingui();
  return (
    <Group gap={4} align="center" wrap="nowrap">
      <ActionIcon size="sm" variant="subtle" aria-label={t`Previous period`} onClick={onPrev} disabled={!canPrev}>
        <IconChevronLeft size={16} aria-hidden="true" />
      </ActionIcon>
      <Text size="sm" fw={500} ta="center" miw="3.5rem">
        {label}
      </Text>
      <ActionIcon size="sm" variant="subtle" aria-label={t`Next period`} onClick={onNext} disabled={!canNext}>
        <IconChevronRight size={16} aria-hidden="true" />
      </ActionIcon>
    </Group>
  );
}
