import { createFileRoute } from '@tanstack/react-router';
import { TradesPage } from '~/features/trades/pages/trades-page';

export const Route = createFileRoute('/_authenticated/_member/trades')({
  component: TradesPage,
  validateSearch: () => ({}) as { page?: number; q?: string }
});
