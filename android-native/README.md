# التام للتجارة — Android Native

Native Android implementation using Kotlin and Jetpack Compose.

## Backend
- Existing Supabase project ref: `ydzmvcqpudymulwxftly`
- Existing Edge Function: `ledger-sync`
- Uses the project's publishable API key and device-session authorization flow.
- The access code is entered at first launch and is not embedded in the source. The returned device session is stored using Android encrypted preferences.

## Implemented foundation
- Arabic RTL native UI with debit, credit, favorites, and reminders tabs.
- Global search across customer name, currency, account number, and numeric balance.
- Favorite updates through the existing shared-ledger sync endpoint.
- Local exact alarm scheduling with Android alarm sound and notification.
- Permission guidance for notifications, exact alarms, and optional overlay access.

## Build
GitHub Actions workflow: `.github/workflows/build-native-android.yml`

## Pending
- The original TS globe PNG shown in the conversation must be added as `app/src/main/res/drawable-nodpi/altam_logo.png` before final launcher icon generation.
- PDF import pipeline, import/change audit trail, reminder editing, and device QA are follow-up milestones.
