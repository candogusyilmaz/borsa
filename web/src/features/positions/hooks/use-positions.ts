import { $api } from '~/api/openapi';

export function usePositions(portfolioId?: string, enabled = true) {
  return $api.useQuery(
    'get',
    '/api/positions',
    {
      params: { query: { portfolioId } }
    },
    { enabled }
  );
}
