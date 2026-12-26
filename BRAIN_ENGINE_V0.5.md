# Hicham AI Scanner — Brain Engine v0.5

This branch adds an offline, advisory-only first analysis engine to the existing Android app.

## Included
- Manual close-price input (20+ values).
- EMA 7 / EMA 20 trend scoring.
- 20-period, 2-standard-deviation Bollinger context.
- Short recent-momentum check.
- Basic Telegram text direction parsing (CALL/PUT, BUY/SELL, Arabic equivalents).
- Output: CALL / PUT / WAIT, heuristic confidence, and a 1- or 5-minute suggested duration.

## Safety and limitations
- No broker connection and no automatic order execution.
- No Martingale or grid order placement.
- Confidence is a heuristic score, not a calibrated probability or a win-rate claim.
- This is not a trained neural network and does not yet predict a verified next candle.
- Backtesting, out-of-sample validation, persisted trade statistics, and proper OHLC candle support remain future work.
- The screen-capture prototype is intentionally not the focus of this branch.

## Build
Run `gradle assembleDebug` with Android Gradle Plugin 8.7.3, Gradle 8.9, and JDK 17.
