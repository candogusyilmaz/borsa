import type { QueryClient } from '@tanstack/react-query';

export function invalidateInvestmentQueries(client: QueryClient, includePortfolios = false) {
  return client.invalidateQueries({
    predicate: ({ queryKey: [method, path] }) =>
      method === 'get' &&
      (path === '/api/trades' ||
        path === '/api/positions' ||
        path === '/api/positions/{positionId}/active-trades' ||
        path === '/api/dashboards/{dashboardId}' ||
        path === '/api/dashboards/{dashboardId}/trades' ||
        (includePortfolios && path === '/api/portfolios'))
  });
}
