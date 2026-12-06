# UI design guidelines

## Foundations

- Use the Warm Paper and Obsidian semantic variables in `web/src/theme/`. Warm Paper uses a `#F3F2EE` canvas, `#FAF9F6` surfaces and `#EAE8E1` raised or hover surfaces. Obsidian uses a `#0D0D0F` canvas, `#131316` surfaces and `#1B1B20` raised or hover surfaces.
- Use the neutral primary fill for main actions and neutral surfaces for selection and allocation, and the accent for focus. Use `--app-finance-profit` and `--app-finance-loss` for signed financial values. Include the sign, a label or another visible cue alongside color.
- Use Inter at 400–600 for product UI, JetBrains Mono for ticker monograms, and tabular numerals for currency, quantities and percentages. Establish hierarchy through type, whitespace and one-pixel dividers. Reserve raised surfaces for navigation and overlays.

## Layout and interaction

- Use the shared `74rem` member container and safe-area-aware horizontal insets for the top bar and main content on every page. Mobile list dividers can extend to the viewport edges while row content follows the shared insets. Use the mobile header for page context and account actions. Keep Dashboard, Portfolios, Positions and Trades in the safe-area-aware bottom navigation.
- Build display layouts with semantic HTML and CSS Modules. Use Mantine for interactive menus, overlays, form controls, tooltips, segmented controls and notifications.
- Use `ResponsiveOverlay` for centered desktop dialogs, right-side inspectors and mobile bottom sheets. Preserve keyboard focus, include an accessible title and keep the mobile body clear of the home indicator.
- Keep desktop actions compact. Use 44px targets for primary controls on coarse pointers, `100dvh` for viewport sizing and `inputMode="decimal"` for price and quantity fields.
- Use a native desktop positions table and two-column mobile rows. Use a single trade list for global, portfolio and position history. Use tabs for the Portfolio sections on mobile and a vertical flow on desktop.

## Adaptive UI architecture

### Shared responsive vs. adaptive presentation variants

- Keep one application and one shared business/application logic layer (queries, mutations, validation, state, formatting, and financial calculations). Never duplicate financial calculations, valuation interpretation, coverage checks, or realized performance logic between mobile and desktop views.
- Default to a **shared responsive component** whenever differences are limited to spacing, typography, grid/flex arrangement, sizing, or small conditional elements that CSS media queries (`@media`) or container queries (`@container`) handle cleanly.
- Create **separate mobile and desktop presentation variants** only when markup, interaction patterns (e.g., desktop `Menu` vs. mobile bottom sheet, desktop `<table>` vs. mobile list rows, desktop vertical sections vs. mobile `Tabs`), information hierarchy, or component composition differ substantially.

### Component naming and boundaries

- Structure adaptive components in a component directory:
  - `component-name.tsx` — adaptive entry point that calls the shared state hook and selects the mobile or desktop variant via `useIsMobile()`.
  - `component-name.mobile.tsx` and `component-name.desktop.tsx` — internal presentation variants focused on rendering and platform-specific interactions.
  - `use-component-name.ts` — shared hook owning derived data, state, and actions needed by both variants (when non-trivial).
  - `component-name.module.css` (plus optional `.mobile.module.css` / `.desktop.module.css`) — component-owned styles.
- Do not use `.web.tsx` suffixes (both mobile and desktop target the web).
- Keep presentation variants internal; export only the adaptive entry point from feature public barrels (`index.ts`) unless an external caller genuinely needs a specific variant.

### State, data ownership, and overlays

- Keep shared state, queries, mutations, and active overlays **above** the mobile/desktop branch so viewport transitions preserve selected dashboards/portfolios, search/filters, sorting, pagination, chart preferences, form values, and loading/error/empty states.
- Never mount both interactive variants and hide one with CSS, and never duplicate queries, subscriptions, or handlers across variants.
- Do not derive reactive query parameters (such as default chart ranges) from live breakpoint changes after mount; initialize viewport-dependent defaults once (e.g., via `isMobileViewport()`) so resizing never overrides user context or triggers unnecessary API requests.
- Use `ResponsiveOverlay` for standard modal/drawer/bottom-sheet workflows. When a workflow requires custom overlay chrome, lock its presentation while open with `useLockedIsMobile(opened)` so mid-interaction resizes do not unmount the form.
- Avoid introducing global store state merely to work around misplaced component boundaries.

### Breakpoints and CSS ownership

- Define shared breakpoints once in `web/src/theme/tokens.ts` (`BREAKPOINTS`: `xs: 30em`, `sm: 48em`, `md: 64em`, `lg: 75em`, `xl: 90em`), consumed by Mantine (`theme.ts`), PostCSS (`$mantine-breakpoint-*`), and runtime hooks (`useIsMobile()` at `48em`, `useInlineInspector()` at `64em`).
- Do not prop-drill `isMobile` through component trees or scatter raw `useMediaQuery` pixel strings across feature files.
- Scope component styles to their owning component CSS Modules. Keep page-level CSS Modules focused on page composition and layout. Prefer CSS variables from `web/src/theme/`, media/container queries for layout-only adaptation, and remove obsolete styles when refactoring.

## Financial data and verification

- Render financial data from the existing OpenAPI types and TanStack Query hooks. Keep calculations scoped to the applicable currency and available data. Only expose undo when the trade response marks it as the latest recorded trade on the position. Display backend valuation and realized results, label priced subtotals, and distinguish unavailable results from zero. See [investment reporting](dashboard-backend-requirements.md).
- After creating or undoing a trade, invalidate affected trade, position, portfolio, dashboard and realized-report queries. Submit trade quantities and prices, including the exact Sell All quantity, as decimal strings. Show validation errors by the affected field or action.
- Verify responsive changes at representative mobile (`390px`), tablet (`768px`–`900px`), and desktop (`1280px`+) viewports, including bidirectional transitions across the `48em` (`768px`) and `64em` (`1024px`) boundaries. Confirm preserved user state, zero duplicate API requests, clean overlays/navigation, light and dark appearance, keyboard operation, safe-area clearance, localization, and no horizontal overflow. Follow the verification commands in [web/AGENTS.md](../../web/AGENTS.md).
