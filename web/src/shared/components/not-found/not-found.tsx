import { Trans } from '@lingui/react/macro';
import { Button, Container, Text } from '@mantine/core';
import { Link } from '@tanstack/react-router';
import { useAuthentication } from '~/features/auth/authentication-context';
import { Illustration } from './illustration';
import classes from './not-found.module.css';

export function NotFound() {
  const { isAuthenticated } = useAuthentication();

  return (
    <main className={classes.root}>
      <Container size="sm" className={classes.inner}>
        <Illustration className={classes.image} />
        <div className={classes.content}>
          <h1 className={classes.title}>
            <Trans>Nothing to see here</Trans>
          </h1>
          <Text c="dimmed" size="md" ta="center" className={classes.description}>
            <Trans>
              Page you are trying to open does not exist. You may have mistyped the address, or the page has been moved to another URL. If
              you think this is an error contact support.
            </Trans>
          </Text>
          <Button component={Link} to={isAuthenticated ? '/dashboard' : '/'} radius="md" size="md">
            <Trans>Take me back to home page</Trans>
          </Button>
        </div>
      </Container>
    </main>
  );
}
