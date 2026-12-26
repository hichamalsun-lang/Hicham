# Elirox-inspired Robot Manager — v0.7

This integration adopts product-level workflow ideas observed in the supplied Elirox package without copying proprietary implementation or assuming broker compatibility.

## Included
- Robot lifecycle: start and stop.
- Strategy profile selection in the app UI.
- Configurable paper stake, daily loss cap, profit target, and maximum consecutive losses.
- Optional virtual trailing drawdown guard.
- Paper-only result tracking (manual outcome entry).
- Session counters and stop-on-risk-limit behavior.

## Safety and scope
- No broker connection, order placement, auto-trading, or Martingale.
- The strategy selector is a profile label for the current Robot Manager; it does not yet execute each selected strategy as a separate live bot.
- Trailing is a virtual session-PnL guard, not a broker stop order.
- Results entered by the user are simulation inputs, not imported broker outcomes.
- Next engineering phase: connect BrainCore signal events to a paper-trade ledger, persist sessions, then add replay/backtesting before any external execution integration.
