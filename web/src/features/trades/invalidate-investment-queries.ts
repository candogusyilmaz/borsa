import type { QueryClient } from '@tanstack/react-query';

export function invalidateInvestmentQueries(client: QueryClient, includePortfolios = false) {
  return client.invalidateQueries({
    predicate: ({ queryKey: [method, path] }) =>
      method === 'get' &&
      (path === '/api/trades' ||
        path === '/api/positions' ||
        path === '/api/positions/{positionId}/active-trades' ||
        path === '/api/dashboards/{dashboardId}' ||
        path === '/api/dashboards/{dashboardId}/realized-profit' ||
        path === '/api/portfolios/{portfolioId}' ||
        path === '/api/portfolios/{portfolioId}/realized-profit' ||
        (includePortfolios && path === '/api/portfolios'))
  });
}
