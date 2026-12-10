import { useLingui } from '@lingui/react/macro';
import { Center, Loader } from '@mantine/core';

export function LoadingView() {
  const { t } = useLingui();
  return (
    <Center h="100%" mih={100} role="status" aria-label={t`Loading…`}>
      <Loader aria-hidden="true" />
    </Center>
  );
}
