import { useLingui } from '@lingui/react/macro';
import { useQueryClient } from '@tanstack/react-query';
import { useParams } from '@tanstack/react-router';
import { useEffect, useMemo, useState } from 'react';
import { parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import { usePositions } from '~/features/positions';
import { alerts } from '~/shared/feedback/alerts';
import { getCurrencySymbol } from '~/shared/format/currency';
import { getNumberFormat, getNumberSeparators } from '~/shared/format/format';
import { useFormat } from '~/shared/format/use-format';
import { useLocale } from '~/shared/i18n/locale-context';
import { invalidateInvestmentQueries } from '../../invalidate-investment-queries';
import type { SelectableAsset } from './asset-picker';
import type { TradeSide } from './store';

function toNumericString(value: number, options?: { minDecimals?: number; maxDecimals?: number }): string {
  return getNumberFormat('en-US', {
    useGrouping: false,
    minimumFractionDigits: options?.minDecimals ?? 0,
    maximumFractionDigits: options?.maxDecimals ?? 20
  }).format(value);
}

function toPrefillPrice(price: number): string {
  return toNumericString(price, { minDecimals: 2, maxDecimals: price < 1 ? 8 : 6 });
}

function toNumber(value: string | number): number {
  if (typeof value === 'number') return Number.isFinite(value) && value > 0 ? value : 0;
  const parsed = Number.parseFloat(value);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
}

export function getHeroLayout(val: string, isMobile: boolean) {
  const text = (val.length > 0 ? val : '0').trim();
  const fontSize = text.length <= 6 ? (isMobile ? 42 : 44) : text.length <= 9 ? (isMobile ? 34 : 36) : isMobile ? 27 : 29;
  let emWidth = 0.22;
  for (const ch of text) emWidth += ch === ',' || ch === '.' ? 0.3 : 0.62;
  return { fontSize, widthEm: Math.max(0.9, Math.min(emWidth, 8.6)).toFixed(2) };
}

export function getPriceInputWidth(val: string) {
  const text = (val.length > 0 ? val : '0,00').trim();
  let emWidth = 0.35;
  for (const ch of text) emWidth += ch === ',' || ch === '.' ? 0.3 : 0.64;
  return `${Math.max(4.4, Math.min(emWidth, 10)).toFixed(2)}em`;
}

export function useTradeForm({
  initialSide,
  initialAssetId,
  initialPortfolioId,
  initialCurrency,
  opened,
  onClose
}: {
  initialSide: TradeSide;
  initialAssetId?: string;
  initialPortfolioId?: string;
  initialCurrency?: string;
  opened: boolean;
  onClose: () => void;
}) {
  const { t } = useLingui();
  const { formatLocale } = useLocale();
  const format = useFormat();
  const numberSeparators = getNumberSeparators(formatLocale);
  const { portfolioId: routePortfolioId } = useParams({ strict: false });
  const client = useQueryClient();

  const portfolios = $api.useQuery('get', '/api/portfolios', {}, { enabled: opened }).data ?? [];
  const assets = $api.useQuery('get', '/api/assets', {}, { enabled: opened }).data ?? [];
  const allPositions = usePositions().data ?? [];

  const [side, setSide] = useState<TradeSide>(initialSide);
  const [chosenPortfolioId, setChosenPortfolioId] = useState<string | undefined>(initialPortfolioId ?? routePortfolioId);
  const [selectedAssetId, setSelectedAssetId] = useState<string | undefined>(initialAssetId);
  const [currencyOverride, setCurrencyOverride] = useState(initialCurrency);
  const [qtyValue, setQtyValue] = useState<string | number>('');
  const [priceValue, setPriceValue] = useState<string | number>('');
  const [priceTouched, setPriceTouched] = useState(false);
  const [executedAt, setExecutedAt] = useState<Date>(() => new Date());
  const [note, setNote] = useState('');

  const activePortfolioId = chosenPortfolioId ?? portfolios[0]?.id;
  const activePortfolio = portfolios.find((p) => p.id === activePortfolioId);

  const portfolioPositions = useMemo(
    () => allPositions.filter((position) => position.portfolio.id === activePortfolioId),
    [allPositions, activePortfolioId]
  );

  const selectableAssets = useMemo<SelectableAsset[]>(() => {
    if (side === 'Sell') {
      const heldAssets = new Map<string, SelectableAsset>();
      for (const { asset, currencyCode, quantity } of portfolioPositions) {
        const current = heldAssets.get(asset.id);
        const supportedCurrencies = current?.supportedCurrencies ?? [];
        supportedCurrencies.push(currencyCode);
        if (!current || currencyCode === currencyOverride) {
          heldAssets.set(asset.id, {
            id: asset.id,
            symbol: asset.symbol,
            name: asset.name,
            supportedCurrencies,
            lastPrice: asset.price,
            heldQuantity: quantity,
            currencyCode
          });
        }
      }
      return [...heldAssets.values()];
    }

    return assets.map((asset) => {
      const defaultCurrency = asset.supportedCurrencies[0] ?? 'TRY';
      const currencyCode =
        asset.id === selectedAssetId && currencyOverride && asset.supportedCurrencies.includes(currencyOverride)
          ? currencyOverride
          : defaultCurrency;
      const held = portfolioPositions.find((position) => position.asset.id === asset.id && position.currencyCode === currencyCode);
      const quoted = allPositions.find((position) => position.asset.id === asset.id && position.currencyCode === currencyCode);
      return {
        id: asset.id,
        symbol: asset.symbol,
        name: asset.name,
        supportedCurrencies: asset.supportedCurrencies,
        lastPrice: (held ?? quoted)?.asset.price,
        heldQuantity: held?.quantity,
        currencyCode
      };
    });
  }, [allPositions, assets, currencyOverride, portfolioPositions, selectedAssetId, side]);

  const selectedAsset = selectableAssets.find((asset) => asset.id === selectedAssetId);
  const currencyCode = selectedAsset?.currencyCode ?? 'TRY';
  const heldPosition = portfolioPositions.find(
    (position) => position.asset.id === selectedAssetId && position.currencyCode === currencyCode
  );

  useEffect(() => {
    if (priceTouched || priceValue !== '' || !selectedAsset?.lastPrice) return;
    setPriceValue(toPrefillPrice(selectedAsset.lastPrice));
  }, [priceTouched, priceValue, selectedAsset?.lastPrice]);

  const qty = toNumber(qtyValue);
  const price = toNumber(priceValue);
  const total = qty * price;
  const exceedsHeld = side === 'Sell' && heldPosition != null && qty > heldPosition.quantity;

  const onSuccess = (tradeSide: TradeSide) => {
    onClose();
    const quantity = format.number(qty, { maximumFractionDigits: 8 });
    const formattedPrice = format.currency(price, {
      currency: currencyCode,
      minimumFractionDigits: 2,
      maximumFractionDigits: price < 1 ? 8 : 4
    });
    const symbol = selectedAsset?.symbol;
    const message = !symbol
      ? t`Trade recorded.`
      : tradeSide === 'Buy'
        ? t`Bought ${quantity} units of ${symbol} at ${formattedPrice}.`
        : t`Sold ${quantity} units of ${symbol} at ${formattedPrice}.`;
    alerts.success(message);
    return invalidateInvestmentQueries(client);
  };

  const mutation = $api.useMutation('post', '/api/portfolios/{portfolioId}/trades', {
    onSuccess: (_, { body }) => onSuccess(body.type === 'BUY' ? 'Buy' : 'Sell'),
    onError: (error, { body }) => {
      const { detail, title } = parseApiError(error);
      alerts.error(
        detail ?? title ?? (body.type === 'BUY' ? t`Could not record the purchase. Try again.` : t`Could not record the sale. Try again.`)
      );
    }
  });

  const isPending = mutation.isPending;
  const canSubmit = Boolean(activePortfolioId && selectedAsset && qty > 0 && price > 0 && !exceedsHeld && !isPending);

  function selectAsset(asset: SelectableAsset) {
    setSelectedAssetId(asset.id);
    setCurrencyOverride(asset.currencyCode);
    setPriceValue(asset.lastPrice != null ? toPrefillPrice(asset.lastPrice) : '');
    setPriceTouched(false);
  }

  function flipSide() {
    const next: TradeSide = side === 'Buy' ? 'Sell' : 'Buy';
    setSide(next);
    if (next === 'Sell' && selectedAssetId && !heldPosition) {
      if (!portfolioPositions.some((position) => position.asset.id === selectedAssetId)) setSelectedAssetId(undefined);
      setPriceValue('');
      setPriceTouched(false);
    }
  }

  function selectPortfolio(nextPortfolioId: string) {
    setChosenPortfolioId(nextPortfolioId);
    if (side === 'Sell' && selectedAssetId) {
      const stillHeld = allPositions.some((p) => p.portfolio.id === nextPortfolioId && p.asset.id === selectedAssetId && p.quantity > 0);
      if (!stillHeld) {
        setSelectedAssetId(undefined);
        setPriceValue('');
        setPriceTouched(false);
      } else if (
        !allPositions.some(
          (position) =>
            position.portfolio.id === nextPortfolioId && position.asset.id === selectedAssetId && position.currencyCode === currencyCode
        )
      ) {
        setPriceValue('');
        setPriceTouched(false);
      }
    }
  }

  function cycleCurrency() {
    if (!selectedAsset || selectedAsset.supportedCurrencies.length <= 1) return;
    const idx = selectedAsset.supportedCurrencies.indexOf(currencyCode);
    setCurrencyOverride(selectedAsset.supportedCurrencies[(idx + 1) % selectedAsset.supportedCurrencies.length]);
    setPriceValue('');
    setPriceTouched(false);
  }

  function submit() {
    if (!canSubmit || !activePortfolioId || !selectedAsset) return;
    mutation.mutate({
      params: { path: { portfolioId: Number(activePortfolioId) } },
      body: {
        type: side === 'Buy' ? 'BUY' : 'SELL',
        assetId: Number(selectedAsset.id),
        currencyCode,
        price,
        quantity: qty,
        executedAt: executedAt.toISOString(),
        notes: note.trim()
      }
    });
  }

  return {
    portfolios,
    activePortfolio,
    selectableAssets,
    selectedAsset,
    heldPosition,
    side,
    qtyValue,
    priceValue,
    executedAt,
    note,
    currencyCode,
    currencySymbol: getCurrencySymbol(currencyCode, formatLocale),
    canCycleCurrency: (selectedAsset?.supportedCurrencies.length ?? 0) > 1,
    numberSeparators,
    total,
    exceedsHeld,
    isPending,
    canSubmit,
    setQtyValue,
    setPriceValue: (value: string | number) => {
      setPriceValue(value);
      setPriceTouched(true);
    },
    fillMaxHeld: () => {
      if (heldPosition) setQtyValue(toNumericString(heldPosition.quantity));
    },
    setExecutedAt,
    setNote,
    selectAsset,
    flipSide,
    selectPortfolio,
    cycleCurrency,
    submit
  };
}
