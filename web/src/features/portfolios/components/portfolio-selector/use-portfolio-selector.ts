import { useDisclosure } from '@mantine/hooks';
import { useParams } from '@tanstack/react-router';
import { $api } from '~/api/openapi';

export function usePortfolioSelector() {
  const { portfolioId } = useParams({ strict: false });
  const [opened, picker] = useDisclosure();
  const [creating, creation] = useDisclosure();
  const portfolios = $api.useQuery('get', '/api/portfolios', {}, { enabled: opened });

  function createPortfolio() {
    picker.close();
    creation.open();
  }

  return {
    portfolioId,
    opened,
    picker,
    creating,
    creation,
    choices: portfolios.data,
    isPending: portfolios.isPending,
    isError: portfolios.isError,
    isFetching: portfolios.isFetching,
    refetch: portfolios.refetch,
    isEmpty: portfolios.data?.length === 0,
    createPortfolio
  };
}

export type PortfolioSelectorModel = ReturnType<typeof usePortfolioSelector>;
