import { Trans, useLingui } from '@lingui/react/macro';
import { ActionIcon, Avatar, Button, Divider, Stack } from '@mantine/core';
import { IconLogout, IconMoon, IconSun } from '@tabler/icons-react';
import { ResponsiveOverlay } from '~/shared/components/responsive-overlay/responsive-overlay';
import { LanguageSelect } from '~/shared/i18n/language-select';
import styles from './account-menu.module.css';
import type { AccountMenuModel } from './use-account-menu';

export function AccountMenuMobile({ model }: { model: AccountMenuModel }) {
  const { t } = useLingui();
  const themeIcon = model.isDark ? <IconSun size={16} aria-hidden="true" /> : <IconMoon size={16} aria-hidden="true" />;

  return (
    <>
      <ActionIcon
        size={36}
        radius="xl"
        variant="transparent"
        className={styles.trigger}
        aria-label={t`Account menu`}
        aria-haspopup="dialog"
        aria-expanded={model.opened}
        onClick={model.open}>
        <Avatar name={model.userName} size={32} radius="xl" classNames={{ placeholder: styles.avatar }} />
      </ActionIcon>
      <ResponsiveOverlay
        opened={model.opened}
        onClose={model.close}
        closeOnClickOutside={!model.isSigningOut}
        closeOnEscape={!model.isSigningOut}
        title={model.displayName}>
        <Stack gap="xs">
          <div className={styles.mobileLanguage}>
            <LanguageSelect showLabel />
          </div>
          <Button justify="start" variant="subtle" onClick={model.toggleTheme} leftSection={themeIcon} disabled={model.isSigningOut}>
            {model.themeLabel}
          </Button>
          <Divider />
          <Button
            justify="start"
            variant="subtle"
            color="loss"
            leftSection={<IconLogout size={16} aria-hidden="true" />}
            onClick={model.signOut}
            loading={model.isSigningOut}>
            <Trans>Sign out</Trans>
          </Button>
        </Stack>
      </ResponsiveOverlay>
    </>
  );
}
