import assert from 'node:assert/strict';
import test from 'node:test';
import { enterTradePrice, executionPrice, updateTradePrice } from '../src/features/trades/workflows/trade-modal/trade-price.ts';

const usd = { id: '61', currencyCode: 'USD', lastPrice: 2.5 };
const tryBuy = { id: '61', currencyCode: 'TRY', lastPrice: 83.25 };

test('USD Sell to TRY Buy to USD Sell binds each payload to its own execution price', () => {
  let price = enterTradePrice(usd, '2.70');
  assert.equal(executionPrice(tryBuy, price), null);
  price = updateTradePrice(tryBuy, price);
  assert.deepEqual(executionPrice(tryBuy, price), { assetId: '61', currencyCode: 'TRY', price: '83.25' });
  price = enterTradePrice(tryBuy, '90.5');
  assert.equal(executionPrice(usd, price), null);
  price = updateTradePrice(usd, price);
  assert.deepEqual(executionPrice(usd, price), { assetId: '61', currencyCode: 'USD', price: '2.50' });
});

test('currency cycling clears the former holding price when the new holding has no quote', () => {
  const eur = { id: '61', currencyCode: 'EUR' };
  const price = updateTradePrice(eur, enterTradePrice(usd, '2.70'));
  assert.equal(price.value, '');
  assert.equal(executionPrice(eur, price), null);
  assert.deepEqual(executionPrice(usd, updateTradePrice(usd, price)), { assetId: '61', currencyCode: 'USD', price: '2.50' });
});

test('the same execution currency retains the entered price across a side change or quote refresh', () => {
  const trySell = { ...tryBuy, lastPrice: 100 };
  const price = enterTradePrice(tryBuy, '087.1250');
  assert.equal(updateTradePrice(trySell, price), price);
  assert.deepEqual(executionPrice(trySell, price), { assetId: '61', currencyCode: 'TRY', price: '87.1250' });
  const prefill = updateTradePrice(tryBuy);
  assert.equal(updateTradePrice(trySell, prefill), prefill);
});

test('late quotes only prefill the current unedited asset and currency', () => {
  const next = { id: '62', currencyCode: 'USD' };
  const previousQuote = updateTradePrice(usd);
  assert.equal(executionPrice(next, previousQuote), null);
  let price = updateTradePrice(next, previousQuote);
  assert.equal(price.value, '');
  price = updateTradePrice({ ...next, lastPrice: 0.12345678 }, price);
  assert.deepEqual(executionPrice(next, price), { assetId: '62', currencyCode: 'USD', price: '0.12345678' });
  const cleared = enterTradePrice(next, '');
  assert.equal(updateTradePrice({ ...next, lastPrice: 5 }, cleared), cleared);
});
