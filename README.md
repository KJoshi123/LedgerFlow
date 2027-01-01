# LedgerFlow

Offline-first Android app for automated spending tracking and efficient task management, built with Kotlin, Jetpack Compose, Material 3, and Room.

## Features
- **Automated Spending Tracking**: Uses `NotificationListenerService` (primary, for GPay, PhonePe, Paytm, CRED, bank apps, and SMS notifications) plus SMS fallback (`SmsReceiver` & 30-day inbox scan) with automatic 2-minute deduplication.
- **Task Manager**: Quick-add bar, priority levels (`Urgent`, `High`, `Medium`, `Low`), due dates, recurring tasks (`Daily`, `Weekly`, `Monthly`), and filters (`Active`, `High+`, `All`, `Done`).
- **100% Local & Private**: All data stays in a local Room SQLite database on your device.

## Install on Android (No PC Needed)
1. Open the **Releases** page of this repository and download `LedgerFlow-debug.apk`.
2. Tap the downloaded APK on your phone (allow *Install unknown apps* if prompted).
3. Inside **LedgerFlow → Setup**, enable **Notification Access** (recommended) and optionally **SMS Permission** for the fallback and 30-day history scan.
