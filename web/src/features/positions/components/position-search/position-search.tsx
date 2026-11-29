import { useLingui } from '@lingui/react/macro';
import { CloseButton, TextInput } from '@mantine/core';
import { IconSearch } from '@tabler/icons-react';
import clsx from 'clsx';
import { useEffect, useRef } from 'react';
import styles from './position-search.module.css';

interface PositionSearchProps {
  value: string;
  onChange: (value: string) => void;
  focus?: boolean;
  id?: string;
  rootClassName?: string;
  inputClassName?: string;
}

export function PositionSearch({ value, onChange, focus, id, rootClassName, inputClassName }: PositionSearchProps) {
  const { t } = useLingui();
  const input = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (focus) input.current?.focus();
  }, [focus]);

  return (
    <TextInput
      id={id}
      ref={input}
      classNames={{ root: clsx(styles.search, rootClassName), input: clsx(styles.input, inputClassName) }}
      size="xs"
      aria-label={t`Search positions`}
      placeholder={focus ? t`Search stocks or portfolios…` : t`Search stocks…`}
      leftSection={<IconSearch size={14} aria-hidden="true" />}
      rightSection={
        value && (
          <CloseButton
            size="xs"
            aria-label={t`Clear search`}
            onClick={() => {
              onChange('');
              input.current?.focus();
            }}
          />
        )
      }
      value={value}
      onChange={(event) => onChange(event.currentTarget.value)}
    />
  );
}
