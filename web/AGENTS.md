# Web instructions

- Work from `web/`. Read the [UI design guidelines](../docs/engineering/ui-design-guidelines.md) for UI changes.
- Keep app composition in `src/app/` and route definitions, guards, and loaders in `src/routes/`. Keep screens and workflows with their features, and generic formatting, feedback, and UI in `src/shared/`.
- Follow the adaptive UI architecture documented in [UI design guidelines](../docs/engineering/ui-design-guidelines.md):
  - Keep one shared application logic layer (queries, mutations, validation, state, formatting, and financial calculations) and never duplicate business logic across mobile and desktop views.
  - Default to shared responsive components using CSS media queries or container queries for layout, spacing, typography, and sizing differences.
  - Split into `component-name.tsx` (adaptive entry point), `component-name.mobile.tsx`, `component-name.desktop.tsx`, `use-component-name.ts`, and component-owned CSS Modules only when markup, interaction patterns, information hierarchy, or composition differ substantially. Never use `.web.tsx`, and do not export presentation variants from public feature entry points unless genuinely needed.
  - Keep shared state, queries, and overlays above the mobile/desktop presentation branch so breakpoint transitions preserve selections, filters, pagination, chart controls, and open workflows without mounting both variants or issuing duplicate requests.
  - Consume breakpoints from `src/theme/tokens.ts` (JS hooks in `src/shared/hooks/use-is-mobile.ts` and `$mantine-breakpoint-*` in CSS) rather than raw ad-hoc `useMediaQuery` strings or prop-drilled `isMobile` booleans.
  - Use `ResponsiveOverlay` for modal/drawer/sheet workflows unless an overlay has custom chrome (in which case lock its presentation while open with `useLockedIsMobile`).
- Use the existing OpenAPI client and TanStack Query for server state. Use Asset for listed investments and Trade for BUY/SELL records. After creating or undoing a trade, invalidate affected trade, position, portfolio, dashboard and realized-report queries. The backend owns financial values and rounding. Keep execution amounts and Sell All quantities as exact decimal strings.
- Use the existing Mantine form, notification, and overlay patterns. Validate near the form and show errors by the affected field or action.
- Authenticated locale preferences take precedence over device defaults once loaded.
- Never manually edit `src/routeTree.gen.ts` or `src/api/schema.d.ts`. Use the Vite router plugin for the route tree. For relevant backend contract changes, run `npm run generate:openapi` against Spring running the current backend code, review the generated diff, and verify affected consumers.
- Use `npm run format` to apply formatting and `npm run check` for read-only Biome verification. The `lint` and `check:fix` scripts also write changes.
- Choose `npm run typecheck` for a focused type check or `npm run build` to verify production output. The build already includes type checking.

## Frontend testing

- Default to the checks above and browser verification. Use temporary smoke tests or scripts when more behavioral verification is useful. A small or empty permanent suite is acceptable when these checks adequately verify behavior.
- Add permanent tests only for clear regression value. Candidates include non-trivial financial calculations, financial input parsing, significant data transformations, critical auth or session behavior, and regressions that are hard to verify reliably with simpler checks.
- Skip routine tests for components, hooks, pages, forms, stores, routes, and UI workflows. Avoid assertions about framework behavior, rendering details, straightforward state changes, or trivial event handlers. Skip frontend coverage targets.
- Get explicit approval before adding Vitest, React Testing Library, Playwright, Cypress, or other frontend testing infrastructure.
