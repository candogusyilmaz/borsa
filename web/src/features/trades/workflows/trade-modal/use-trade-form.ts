import { useLingui } from '@lingui/react/macro';
import { useQueryClient } from '@tanstack/react-query';
import { useParams } from '@tanstack/react-router';
import { useMemo, useRef, useState } from 'react';
import { applyFormApiErrors, parseApiError } from '~/api/errors';
import { $api } from '~/api/openapi';
import { usePositions } from '~/features/positions';
import { alerts } from '~/shared/feedback/alerts';
import { getCurrencySymbol } from '~/shared/format/currency';
import { getNumberSeparators } from '~/shared/format/format';
import { useFormat } from '~/shared/format/use-format';
import { useLocale } from '~/shared/i18n/locale-context';
import { invalidateInvestmentQueries } from '../../invalidate-investment-queries';
import type { SelectableAsset } from './asset-picker';
import type { TradeSide } from './store';
import { enterTradePrice, executionDecimal, executionPrice, updateTradePrice } from './trade-price';

function decimalUnits(value: string) {
  const [whole, fraction = ''] = value.split('.');
  return BigInt(whole + fraction.padEnd(18, '0'));
}

function estimateGroupingCount(val: string) {
  const [whole = ''] = val.trim().split(/[.,]/);
  const digits = whole.replace(/\D/g, '').length;
  return digits > 3 ? Math.floor((digits - 1) / 3) : 0;
}

export function getHeroLayout(val: string) {
  const text = (val.length > 0 ? val : '0').trim();
  const groupCount = estimateGroupingCount(text);
  const visualLength = text.length + groupCount;
  const sizeTier = visualLength <= 6 ? 'lg' : visualLength <= 9 ? 'md' : 'sm';
  let emWidth = 0.28 + groupCount * 0.3;
  for (const ch of text) emWidth += ch === ',' || ch === '.' ? 0.3 : 0.62;
  return { sizeTier, widthEm: Math.max(0.9, Math.min(emWidth, 10.5)).toFixed(2) };
}

export function getPriceInputWidth(val: string) {
  const text = (val.length > 0 ? val : '0,00').trim();
  const groupCount = estimateGroupingCount(text);
  let emWidth = 0.4 + groupCount * 0.3;
  for (const ch of text) emWidth += ch === ',' || ch === '.' ? 0.3 : 0.64;
  return `${Math.max(4.4, Math.min(emWidth, 11.5)).toFixed(2)}em`;
}

interface SubmittedTradeSnapshot {
  side: TradeSide;
  symbol?: string;
  quantity: string;
  price: number;
  currencyCode?: string;
}

export function useTradeForm({
  initialSide,
  initialAssetId,
  initialPortfolioId,
  initialCurrency,
  opened,
  onClose,
  onSideChange,
  onPendingChange
}: {
  initialSide: TradeSide;
  initialAssetId?: string;
  initialPortfolioId?: string;
  initialCurrency?: string;
  opened: boolean;
  onClose: () => void;
  onSideChange?: (side: TradeSide) => void;
  onPendingChange?: (pending: boolean) => void;
}) {
  const { t } = useLingui();
  const { formatLocale } = useLocale();
  const format = useFormat();
  const numberSeparators = getNumberSeparators(formatLocale);
  const { portfolioId: routePortfolioId } = useParams({ strict: false });
  const client = useQueryClient();

  const portfoliosQuery = $api.useQuery('get', '/api/portfolios', {}, { enabled: opened });
  const assetsQuery = $api.useQuery('get', '/api/assets', {}, { enabled: opened });
  const positionsQuery = usePositions(undefined, opened);

  const portfolios = portfoliosQuery.data ?? [];
  const assets = assetsQuery.data ?? [];
  const allPositions = positionsQuery.data?.positions ?? [];

  const [side, setSide] = useState<TradeSide>(initialSide);
  const [chosenPortfolioId, setChosenPortfolioId] = useState<string | undefined>(initialPortfolioId ?? routePortfolioId);
  const [selectedAssetId, setSelectedAssetId] = useState<string | undefined>(initialAssetId);
  const [currencyOverride, setCurrencyOverride] = useState(initialCurrency);
  const [qtyValue, setQtyValue] = useState('');
  const [storedPrice, setStoredPrice] = useState<ReturnType<typeof updateTradePrice>>();
  const [executedAt, setExecutedAt] = useState<Date>(() => new Date());
  const [note, setNote] = useState('');
  const [submitError, setSubmitError] = useState<string | null>(null);
  const submittedSnapshot = useRef<SubmittedTradeSnapshot | null>(null);

  const activePortfolioId = chosenPortfolioId ?? portfolios[0]?.id;
  const activePortfolio = portfolios.find((p) => p.id === activePortfolioId);

  const portfolioPositions = useMemo(
    () => allPositions.filter((position) => position.portfolio.id === activePortfolioId),
    [allPositions, activePortfolioId]
  );

  const selectableAssets = useMemo<SelectableAsset[]>(() => {
    if (side === 'Sell') {
      const heldAssets = new Map<string, SelectableAsset>();
      for (const { asset, currencyCode, quantity, quote } of portfolioPositions) {
        const current = heldAssets.get(asset.id);
        const supportedCurrencies = current?.supportedCurrencies ?? [];
        supportedCurrencies.push(currencyCode);
        if (!current || currencyCode === currencyOverride) {
          heldAssets.set(asset.id, {
            id: asset.id,
            symbol: asset.symbol,
            name: asset.name,
            marketCode: asset.marketCode,
            type: asset.type,
            supportedCurrencies,
            lastPrice: quote?.price,
            heldQuantity: quantity,
            currencyCode
          });
        }
      }
      return [...heldAssets.values()];
    }

    return assets.map((asset) => {
      const currencyCode = asset.quoteCurrencyCode;
      const held = portfolioPositions.find((position) => position.asset.id === asset.id && position.currencyCode === currencyCode);
      const quoted = allPositions.find((position) => position.asset.id === asset.id && position.currencyCode === currencyCode);
      return {
        id: asset.id,
        symbol: asset.symbol,
        name: asset.name,
        marketCode: asset.marketCode,
        type: asset.type,
        supportedCurrencies: [currencyCode],
        lastPrice: (held ?? quoted)?.quote?.price,
        heldQuantity: held?.quantity,
        currencyCode
      };
    });
  }, [allPositions, assets, currencyOverride, portfolioPositions, side]);

  const selectedAsset = selectableAssets.find((asset) => asset.id === selectedAssetId);
  const currencyCode = selectedAsset?.currencyCode;
  const heldPosition = portfolioPositions.find(
    (position) => position.asset.id === selectedAssetId && position.currencyCode === currencyCode
  );

  // Reconcile the price in the same render as the execution currency, before it can be submitted.
  const tradePrice = updateTradePrice(selectedAsset, storedPrice);
  if (tradePrice !== storedPrice) setStoredPrice(tradePrice);
  const priceValue = tradePrice?.value ?? '';
  const quantityInput = executionDecimal(qtyValue);
  const submittedPrice = executionPrice(selectedAsset, tradePrice);
  const priceInput = submittedPrice?.price;
  const qty = quantityInput == null ? 0 : Number(quantityInput);
  const price = priceInput == null ? 0 : Number(priceInput);
  const total = qty * price;
  const exceedsHeld =
    side === 'Sell' &&
    heldPosition != null &&
    quantityInput != null &&
    decimalUnits(quantityInput) > decimalUnits(heldPosition.availableQuantity);

  const onSuccess = (tradeSide: TradeSide) => {
    const snap = submittedSnapshot.current;
    onPendingChange?.(false);
    onClose();
    const quantity = (snap?.quantity ?? '').replace('.', numberSeparators.decimalSeparator);
    const snapPrice = snap?.price ?? 0;
    const formattedPrice = format.currency(snapPrice, {
      currency: snap?.currencyCode,
      minimumFractionDigits: 2,
      maximumFractionDigits: snapPrice < 1 ? 8 : 4
    });
    const symbol = snap?.symbol;
    const message = !symbol
      ? t`Trade recorded.`
      : tradeSide === 'Buy'
        ? t`Bought ${quantity} units of ${symbol} at ${formattedPrice}.`
        : t`Sold ${quantity} units of ${symbol} at ${formattedPrice}.`;
    alerts.success(message);
    return invalidateInvestmentQueries(client);
  };

  const mutation = $api.useMutation('post', '/api/portfolios/{portfolioId}/trades', {
    onMutate: () => {
      setSubmitError(null);
      onPendingChange?.(true);
    },
    onSuccess: (_, { body }) => onSuccess(body.type === 'BUY' ? 'Buy' : 'Sell'),
    onError: (error, { body }) => {
      onPendingChange?.(false);
      const messages: string[] = [];
      applyFormApiErrors(error, (_field, message) => {
        messages.push(message);
      });
      const { detail, title } = parseApiError(error);
      const fallback =
        messages[0] ??
        detail ??
        title ??
        (body.type === 'BUY' ? t`Could not record the purchase. Try again.` : t`Could not record the sale. Try again.`);
      setSubmitError(fallback);
      alerts.error(fallback);
    }
  });

  const isPending = mutation.isPending;
  const canSubmit = Boolean(activePortfolioId && selectedAsset && quantityInput && priceInput && !exceedsHeld && !isPending);

  function selectAsset(asset: SelectableAsset) {
    setSubmitError(null);
    setSelectedAssetId(asset.id);
    setCurrencyOverride(asset.currencyCode);
  }

  function flipSide() {
    if (isPending) return;
    setSubmitError(null);
    const next: TradeSide = side === 'Buy' ? 'Sell' : 'Buy';
    setSide(next);
    onSideChange?.(next);
    if (next === 'Sell' && selectedAssetId && !portfolioPositions.some((position) => position.asset.id === selectedAssetId)) {
      setSelectedAssetId(undefined);
    }
  }

  function selectPortfolio(nextPortfolioId: string) {
    if (isPending) return;
    setSubmitError(null);
    setChosenPortfolioId(nextPortfolioId);
    if (side === 'Sell' && selectedAssetId) {
      const stillHeld = allPositions.some((p) => p.portfolio.id === nextPortfolioId && p.asset.id === selectedAssetId && p.quantity > 0);
      if (!stillHeld) setSelectedAssetId(undefined);
    }
  }

  function cycleCurrency() {
    if (isPending || !selectedAsset || selectedAsset.supportedCurrencies.length <= 1) return;
    setSubmitError(null);
    const idx = selectedAsset.supportedCurrencies.indexOf(selectedAsset.currencyCode);
    setCurrencyOverride(selectedAsset.supportedCurrencies[(idx + 1) % selectedAsset.supportedCurrencies.length]);
  }

  function submit() {
    if (!canSubmit || !activePortfolioId || !quantityInput || !submittedPrice) return;
    submittedSnapshot.current = {
      side,
      symbol: selectedAsset?.symbol,
      quantity: quantityInput,
      price,
      currencyCode
    };
    mutation.mutate({
      params: { path: { portfolioId: activePortfolioId } },
      body: {
        type: side === 'Buy' ? 'BUY' : 'SELL',
        ...submittedPrice,
        quantity: quantityInput,
        executedAt: executedAt.toISOString(),
        notes: note.trim()
      }
    });
  }

  const assetsLoading = side === 'Sell' ? positionsQuery.isPending : assetsQuery.isPending;
  const assetsError = side === 'Sell' ? positionsQuery.isError : assetsQuery.isError;
  const retryAssets = () => {
    if (side === 'Sell') void positionsQuery.refetch();
    else void assetsQuery.refetch();
  };

  return {
    portfolios,
    portfoliosLoading: portfoliosQuery.isPending,
    portfoliosError: portfoliosQuery.isError,
    retryPortfolios: () => void portfoliosQuery.refetch(),
    activePortfolio,
    selectableAssets,
    assetsLoading,
    assetsError,
    retryAssets,
    selectedAsset,
    heldPosition,
    side,
    qtyValue,
    priceValue,
    executedAt,
    note,
    currencyCode,
    currencySymbol: currencyCode ? getCurrencySymbol(currencyCode, formatLocale) : '',
    canCycleCurrency: (selectedAsset?.supportedCurrencies.length ?? 0) > 1,
    numberSeparators,
    total,
    exceedsHeld,
    invalidQuantity: qtyValue !== '' && quantityInput == null,
    invalidPrice: priceValue !== '' && priceInput == null,
    submitError,
    isPending,
    canSubmit,
    setQtyValue: (value: string) => {
      setSubmitError(null);
      setQtyValue(value);
    },
    setPriceValue: (value: string) => {
      setSubmitError(null);
      if (selectedAsset) setStoredPrice(enterTradePrice(selectedAsset, value));
    },
    fillMaxHeld: () => {
      if (isPending) return;
      setSubmitError(null);
      if (heldPosition) setQtyValue(heldPosition.availableQuantity);
    },
    setExecutedAt: (date: Date) => {
      setSubmitError(null);
      setExecutedAt(date);
    },
    setNote,
    selectAsset,
    flipSide,
    selectPortfolio,
    cycleCurrency,
    submit
  };
}
