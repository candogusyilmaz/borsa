import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Divider, PasswordInput, Stack, TextInput } from '@mantine/core';
import { Link } from '@tanstack/react-router';
import { AuthLegalNotice } from '~/features/auth/components/auth-legal-notice';
import { AuthShell } from '~/features/auth/components/auth-shell/auth-shell';
import { GoogleSignInButton } from '~/features/auth/components/google-sign-in-button';
import { useLoginView } from '~/features/auth/hooks/use-login-view';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import styles from './auth.module.css';

export function LoginPage() {
  const { t } = useLingui();
  const isMobile = useIsMobile();
  const model = useLoginView();
  const controlSize = isMobile ? 'md' : 'sm';

  return (
    <AuthShell
      title={<Trans>Sign in to Canverse</Trans>}
      subtitle={<Trans>Continue with Google or your email</Trans>}
      footer={
        <>
          <Trans>New to Canverse?</Trans>{' '}
          <Link to="/register" className={styles.footerLink}>
            <Trans>Create an account</Trans>
          </Link>
        </>
      }
      legal={<AuthLegalNotice />}>
      <div className={styles.formBody}>
        <GoogleSignInButton onError={model.handleGoogleError} loading={model.isGooglePending} disabled={model.isPasswordPending} />

        <div className={styles.divider}>
          <Divider
            label={t({ message: 'Or continue with', comment: 'Separator between Google sign-in and email form' })}
            labelPosition="center"
          />
        </div>

        <form onSubmit={model.handleSubmit} noValidate>
          <Stack gap={controlSize}>
            <TextInput
              type="email"
              inputMode="email"
              autoComplete="email"
              autoCapitalize="none"
              spellCheck={false}
              disabled={model.isPending}
              size={controlSize}
              label={t`Email`}
              placeholder={t`Enter your email address`}
              {...model.form.getInputProps('username')}
            />
            <PasswordInput
              size={controlSize}
              autoComplete="current-password"
              disabled={model.isPending}
              visibilityToggleFocusable
              visibilityToggleButtonProps={{
                'aria-label': t`Toggle password visibility`
              }}
              label={t`Password`}
              placeholder={t`Enter your password`}
              {...model.form.getInputProps('password')}
            />
            <Button
              className={styles.submitButton}
              size={controlSize}
              radius="sm"
              loading={model.isPasswordPending}
              disabled={model.isGooglePending}
              type="submit"
              fullWidth>
              <Trans>Sign in</Trans>
            </Button>
          </Stack>
        </form>
      </div>
    </AuthShell>
  );
}
