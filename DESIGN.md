# Flighty-Lite Design System (Impeccable Anchor)

## Visual Direction
Replicate **Flighty iOS** with surgical precision: a tactile, high-contrast aviation instrument — **never** a generic SaaS dashboard.

## Anti-Slop Rules (pbakaus/impeccable)
1. **No nested cards inside cards.** Use clean full-bleed surfaces separated by `0.5.dp` hairline dividers (`#E5E5EA` on light, `10%` white on dark).
2. **No gray text on colored backgrounds.** On colored cards (indigo Passport, crimson Delay), use pure `#FFFFFF` primary text and `75%` white secondary text.
3. **No uneven spacing or floating clutter.** Strict `4.dp` grid (`16.dp` or `20.dp` horizontal margins everywhere, `44.dp` minimum touch targets).
4. **Intentional typography hierarchy.** Huge bold tabular numbers (`32.sp`–`48.sp`, `FontWeight.Bold`, `fontFeatureSettings = "tnum"`) for countdowns and passport metrics; crisp `11.sp` tracked uppercase labels (`letterSpacing = 1.sp`).
5. **Two distinct, purposeful visual modes:**
   - **Home (`My Flights`):** Bright full-bleed interactive `osmdroid` map on top (`46%` height) with glowing great-circle flight arcs + IATA pills + auto-zoom to route; pure crisp `#FFFFFF` floating rounded sheet (`topStart = 28.dp, topEnd = 28.dp`) overlapping below.
   - **Passport (`Profile`):** Deep royal indigo (`#12082E` → `#1E0B4B`) full-bleed canvas with:
     1. **Flighty Passport Hero Card** (dark indigo gradient, world route arc header, `MY FLIGHTY PASSPORT` / `PASSPORT • PASS • PASAPORTE`, bold tabular metrics, monospace MRZ strip).
     2. **Crimson Delay Karma Card** (`#991B1B` → `#450A0A`, huge white delay total + average).
     3. **Silver Aircraft Card** (`#F1F5F9` → `#E2E8F0`, dark navy `#0F172A` typography).
