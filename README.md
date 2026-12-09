# GammaERP

GammaERP is a small-shop ERP for Android. It runs offline on SQLite and can sync two phones through an optional Supabase backend. Money is stored as whole cents (`Long`), and all data goes through `LocalStore`.

The repo also contains `shopdesk`, a web retail manager (Vite + React + Cloudflare Worker).

## Android app

- Package: `com.gammaerp.android.shop`
- Current version: `1.10.0` (versionCode 23)
- Min SDK: see `android/app/build.gradle.kts`

### Features (1.10.0)

- Material 3 look with six color palettes (Violet default, Mint, Ocean, Coral, Lime, Rose).
- Sales, purchases, expenses, ledger, customers, suppliers, products, courier payouts.
- Multiple images on any record that supports images (stored as comma-joined file names).
- Ledger opening balance.
- Header bar: balance (rightmost), search, then a page-specific action.
- Customer debt payments recorded when an order due is cleared.
- Universal search across orders, purchases, expenses, ledger entries, customers, suppliers and products; results open a detail sheet with "See the original transaction".
- Expense categories added inline show up at once.
- Return courier charge can be paid by the shop and is recorded as an expense and summed on the courier screen.
- Optional Supabase two-phone sync with backup watchdog.

### Build

```bash
cd android
export JAVA_HOME="$(cd .. && pwd)/.toolchain/jdk-21.0.13.1+2"
bash ../.toolchain/gradle-8.13/bin/gradle assembleDebug testDebugUnitTest assembleRelease --console=plain
```

Release APK is signed with the keystore in `android/keystore.properties` (gitignored).

### Tests

```bash
cd android
bash ../.toolchain/gradle-8.13/bin/gradle testDebugUnitTest --console=plain
```

## Web app (shopdesk)

```bash
npm install
npm run dev        # vite dev
npm run build      # vite build + worker build
npm run local      # build + wrangler dev on 8787
```

## Changelog

### 1.10.0
- New Material 3 colors and shapes; six palettes.
- Multiple images anywhere images are supported.
- Opening balance in the ledger.
- Reworked header bar (balance, search, page action).
- Customer debt payments recorded when the due is cleared.
- Removed "COD awaiting payout" text.
- Removed per-screen search bars; strengthened universal search with a detail sheet.
- Purchase and expense cards now match sales cards.
- Expense categories added inline show immediately.
- Return courier charge paid by the shop recorded as an expense and in courier payouts.

### 1.9.2
- Settings groups, movable bottom bar, Ledger and corrections.

### 1.8.3
- Correctable outside payments, safer sync, backup watchdog.

### 1.8.1 / 1.8.2
- Outside payments, swipeable tabs, header sync.

### 1.8.0
- Multiple product photos, pull-to-refresh, top balance icon, haptics toggle.

### 1.7.0
- COD above the total, order status rules, tracking IDs and payment proofs.

### 1.6.5
- Gamma icon; one installable package from now on.

### 1.6.4
- Show which sync request was refused and why.

### 1.6.3
- Reach the sync server from a background thread.

### 1.6.2
- A build the phone will accept, closer sharing, money fixes.

### 1.6.0
- Keep poisha when loading amounts into edit fields.

### Earlier
- Round B: offline-first sync to a shared shop.
- Round A: schema v8, extra charge, payout refs and the setup wizard.
- Baseline: GammaERP 1.3.0 (versionCode 5).

## License

ISC (see `package.json`). Android app proprietary to the owner.
