import { Trans, useLingui } from '@lingui/react/macro';
import { IconArrowLeft } from '@tabler/icons-react';
import { Link } from '@tanstack/react-router';
import clsx from 'clsx';
import { useAuthentication } from '~/features/auth/authentication-context';
import { BrandLogo } from '~/shared/components/brand-logo';
import { ThemeToggle } from '~/shared/components/theme-toggle';
import { useIsMobile } from '~/shared/hooks/use-is-mobile';
import { LanguageSelect } from '~/shared/i18n/language-select';
import { LEGAL_CONTACT_EMAIL, LEGAL_CONTACT_HREF, type LegalDocumentId, legalDocuments } from './legal-content';
import styles from './legal-page.module.css';

export function LegalPage({ documentId }: { documentId: LegalDocumentId }) {
  const { t } = useLingui();
  const isMobile = useIsMobile();
  const { isAuthenticated } = useAuthentication();
  const siblingId: LegalDocumentId = documentId === 'terms' ? 'privacy' : 'terms';
  const document = legalDocuments[documentId];
  const siblingTo = siblingId === 'terms' ? '/terms' : '/privacy';
  const siblingLabel = legalDocuments[siblingId].title;

  return (
    <div className={styles.page}>
      <a href="#main-content" className={styles.skipLink}>
        <Trans>Skip to main content</Trans>
      </a>

      <header className={styles.header}>
        <div className={styles.headerInner}>
          <Link to="/" className={styles.brand} aria-label={t`Canverse home`}>
            <BrandLogo />
          </Link>

          <div className={styles.headerActions}>
            <LanguageSelect />
            <ThemeToggle />
            {!isMobile && (
              <Link to={isAuthenticated ? '/dashboard' : '/login'} className={styles.navLink}>
                {isAuthenticated ? <Trans>Dashboard</Trans> : <Trans>Sign in</Trans>}
              </Link>
            )}
          </div>
        </div>
      </header>

      <main id="main-content" tabIndex={-1} className={styles.main}>
        <article key={document.id} className={clsx(styles.article, 'app-page-enter')}>
          <Link to="/" className={styles.backLink}>
            <IconArrowLeft size={15} stroke={1.7} aria-hidden="true" />
            <Trans>Back to home</Trans>
          </Link>

          <header className={styles.docHeader}>
            <span className={styles.draftBadge}>
              <Trans>Draft</Trans>
            </span>
            <h1 className={styles.title}>{t(document.title)}</h1>
            <p className={styles.summary}>{t(document.summary)}</p>
            <p className={styles.notice}>{t(document.placeholderNotice)}</p>
          </header>

          <ol className={styles.sections}>
            {document.sections.map((section) => (
              <li key={section.id} className={styles.section}>
                <h2>{t(section.heading)}</h2>
                <p>{t(section.body)}</p>
              </li>
            ))}
          </ol>

          <section className={styles.contactSection}>
            <h2>
              <Trans>Contact</Trans>
            </h2>
            <p>
              <Trans>
                If you have questions about this notice, email{' '}
                <a href={LEGAL_CONTACT_HREF} className={styles.inlineLink}>
                  {LEGAL_CONTACT_EMAIL}
                </a>
                .
              </Trans>
            </p>
          </section>
        </article>
      </main>

      <footer className={styles.footer}>
        <div className={styles.footerInner}>
          {!isMobile && <span className={styles.footerBrand}>Canverse</span>}
          <nav className={styles.footerLinks} aria-label={t`Footer links`}>
            <Link to={siblingTo}>{t(siblingLabel)}</Link>
            {isAuthenticated ? (
              <Link to="/dashboard">
                <Trans>Dashboard</Trans>
              </Link>
            ) : (
              <>
                <Link to="/login">
                  <Trans>Sign in</Trans>
                </Link>
                <Link to="/register">
                  <Trans>Create account</Trans>
                </Link>
              </>
            )}
            <a href={LEGAL_CONTACT_HREF}>
              <Trans>Contact</Trans>
            </a>
          </nav>
        </div>
      </footer>
    </div>
  );
}
