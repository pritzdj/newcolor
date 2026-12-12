# GNE Stock — Garden of North East

Tea stock, orders, invoices and labels, synced live through Firebase between:

- **Android app**: the APK on the `gne-stock-latest` release (works offline, syncs when online)
- **Web version**: GitHub Pages from the `gne-web` branch (any phone or computer)
- **Desktop app**: open the web version in Chrome or Edge and choose *Install app*

The shared app lives in `shared/web`. Put the Firebase web config in `shared/web/firebase-config.js`,
or paste it into the setup screen on first launch. Staff accounts are added in Firebase → Authentication → Users.
