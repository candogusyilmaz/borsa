import { Trans, useLingui } from '@lingui/react/macro';
import { Button, Divider, PasswordInput, Stack, TextInput } from '@mantine/core';
import { Link } from '@tanstack/react-router';
import { AuthLegalNotice } from '~/features/auth/components/auth-legal-notice';
import { AuthShell } from '~/features/auth/components/auth-shell/auth-shell';
import { GoogleSignInButton } from '~/features/auth/components/google-sign-in-button';
import { useRegisterView } from '~/features/auth/hooks/use-register-view';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import styles from './auth.module.css';

export function RegisterPage() {
  const { t } = useLingui();
  const isMobile = useIsMobile();
  const model = useRegisterView();
  const controlSize = isMobile ? 'md' : 'sm';

  return (
    <AuthShell
      wide
      title={<Trans>Create your account</Trans>}
      subtitle={<Trans>Continue with Google or your email</Trans>}
      footer={
        <>
          <Trans>Already have an account?</Trans>{' '}
          <Link to="/login" className={styles.footerLink}>
            <Trans>Sign in</Trans>
          </Link>
        </>
      }
      legal={<AuthLegalNotice />}>
      <div className={styles.formBody}>
        <GoogleSignInButton onError={model.handleGoogleError} disabled={model.isPending} />

        <div className={styles.divider}>
          <Divider
            label={t({ message: 'Or continue with', comment: 'Separator between Google sign-in and email form' })}
            labelPosition="center"
          />
        </div>

        <form onSubmit={model.handleSubmit} noValidate>
          <Stack gap={controlSize}>
            <div className={styles.nameRow}>
              <TextInput
                size={controlSize}
                label={t`First name`}
                autoComplete="given-name"
                disabled={model.isPending}
                withAsterisk
                {...model.form.getInputProps('firstName')}
              />
              <TextInput
                size={controlSize}
                label={t`Last name`}
                autoComplete="family-name"
                disabled={model.isPending}
                withAsterisk
                {...model.form.getInputProps('lastName')}
              />
            </div>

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
              withAsterisk
              {...model.form.getInputProps('email')}
            />

            <PasswordInput
              size={controlSize}
              autoComplete="new-password"
              disabled={model.isPending}
              visibilityToggleFocusable
              visibilityToggleButtonProps={{
                'aria-label': t`Toggle password visibility`
              }}
              label={t`Password`}
              description={t`Use 8 to 20 characters.`}
              placeholder={t`Enter your password`}
              withAsterisk
              {...model.form.getInputProps('password')}
            />

            <PasswordInput
              size={controlSize}
              autoComplete="new-password"
              disabled={model.isPending}
              visibilityToggleFocusable
              visibilityToggleButtonProps={{
                'aria-label': t`Toggle password visibility`
              }}
              label={t`Confirm password`}
              placeholder={t`Re-enter your password`}
              withAsterisk
              {...model.form.getInputProps('confirmPassword')}
            />

            <Button className={styles.submitButton} size={controlSize} radius="sm" loading={model.isPending} type="submit" fullWidth>
              <Trans>Create account</Trans>
            </Button>
          </Stack>
        </form>
      </div>
    </AuthShell>
  );
}
