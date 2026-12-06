# Web instructions

- Work from `web/`. Follow nearby React and TypeScript conventions. Keep composition in `src/app/`, TanStack Router definitions and loaders in `src/routes/`, screens and workflows with their features, and reusable UI and formatting in `src/shared/`.
- Default to responsive components. Share data, state and business logic across layouts. Follow the [UI design guidelines](../docs/engineering/ui-design-guidelines.md) for adaptive components, breakpoints, Mantine controls and overlays.
- Use the generated OpenAPI client and TanStack Query for server state. Render backend financial values and preserve exact decimal strings for execution inputs. Use Lingui for user-facing text and prefer the authenticated locale once loaded.
- Regenerate `src/api/schema.d.ts` with `npm run generate:openapi` against the updated backend. Let the Vite router plugin generate `src/routeTree.gen.ts`.
- Use `npm run format` to apply formatting and `npm run check` for a read-only Biome check. Use `npm run typecheck` for a focused type check or `npm run build` to verify production output.
- Verify affected workflows in the browser when the UI changes. Reserve permanent tests for meaningful regressions and ask before adding a new frontend test framework.
