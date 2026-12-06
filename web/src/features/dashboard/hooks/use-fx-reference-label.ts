import { useLingui } from '@lingui/react/macro';
import type { components } from '~/api/schema';
import { useFormat } from '~/shared/format/use-format';

type Valuation = components['schemas']['Valuation'];

export function useFxReferenceLabel() {
  const { t } = useLingui();
  const format = useFormat();
  return ({ fxRateDate }: Valuation) => {
    if (!fxRateDate) return undefined;
    const fixingDate = format.date(new Date(fxRateDate), { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
    return t({ comment: 'ECB reference exchange rate and its calendar date', message: `ECB reference FX · ${fixingDate}` });
  };
}
