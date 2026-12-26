# Pocket Option Alpha bridge integration — v0.9 plan

## Current verified state
- The current Hicham Android branch has BrainCore, a paper ledger, backtesting, and a paper-only robot manager.
- The app currently has no Pocket Option WebView or broker adapter in its active MainActivity.
- Previously supplied Alpha One source snippets show a content-script message flow with BRIDGE_READY, OPEN_ORDER, CLOSE_ORDER, TRADE_ERROR, and a separate page bridge. Those snippets do not establish that the bridge is an official or stable Pocket Option API.
- The Hicham v0.3 README explicitly described its Pocket Option WebSocket bridge as read-only and stated that it did not contain PLACE_TRADE or click CALL/PUT.

## Integration boundary
1. Keep BrainCore as the only signal authority: CALL / PUT / WAIT and 1- or 5-minute duration.
2. Treat any Alpha-derived market feed as untrusted input. Validate symbol, timestamps, OHLC values, and data freshness before analysis.
3. Convert a non-WAIT BrainCore result into a typed trade intent.
4. Pass the intent through PocketOptionDemoGate. The gate is demo-only, rejects REAL/UNKNOWN accounts, WAIT, stale/duplicate signals, invalid amounts, unsupported expiries, daily limits, and loss-streak limits.
5. The gate only approves or rejects an intent. It deliberately does not send an order. The app must continue to show this as "intent approved", not "order placed".
6. Persist all intents, confirmations, and outcomes in the existing paper ledger before considering any supported broker integration.

## Why execution is not enabled in this change
The Alpha source supplied so far is incomplete for safely implementing an order adapter: the full bridge implementation, its message schema, account-environment verification, and authoritative order confirmation handling have not been audited. Reverse-engineered private WebSocket commands may break, expose account sessions, or conflict with platform terms. Do not replay or copy private authenticated traffic, extract session tokens, or claim a successful order from a button click alone.

## Required evidence before a real demo adapter
- Full user-provided bridge source and license/provenance review.
- Verify current Pocket Option terms and an officially supported integration route.
- Confirm demo environment from platform state, not a user-editable label.
- Define a narrow typed command schema; never forward arbitrary JavaScript or raw WebSocket frames.
- Require explicit user arming, visible kill switch, max amount, max trades/day, daily loss cap, max consecutive losses, duplicate prevention, and immutable audit log.
- Verify server-side order-open and close/result events; time out safely if confirmation is missing.
- Run automated tests for stale signals, duplicate IDs, wrong symbol, real/unknown environment, WAIT, invalid duration/amount, risk limits, disconnects, and malformed messages.
- Build through GitHub Actions and test manually on Demo. Do not merge to main until review and successful test.

## Current implementation
PocketOptionDemoGate.kt implements the intent validation boundary only. It has no network access and cannot place trades. It is an initial safety component, not a broker connection.
