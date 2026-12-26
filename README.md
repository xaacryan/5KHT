# 5KHT — Hardening Tunnel Manual

An offline-first, searchable digital replacement for the hardening tunnel's physical drawing and technical manual.

## Initial equipment index

- Inlet 1: IB1 belt, IS1 pusher, IM1 plate
- Inlet 2: IB2 belt, IS2 pusher, IM2 plate
- Inlet 3: IB3 belt, IS3 pusher, IM3 plate
- Outlet: UB belt, US pusher, UM plate

## Current foundation

- Search equipment identifiers, names, sections, and custom field names/values.
- Open an equipment record and add arbitrary custom fields.
- Edit the basic equipment record.
- SQLite local storage for offline use.
- Database tables prepared for equipment relationships and revision history.

## Important next milestones

1. Complete editing/deleting custom fields, relationships, and revision restore.
2. Add drawings, photos, documents, and maintenance records as linked attachments.
3. Add Firebase cloud sync and Storage for attachments.
4. Enforce public read and administrator-only writes with Firebase Authentication custom claims and Firestore/Storage Security Rules.
5. Add PDF, XLSX, CSV, and JSON export.
6. Add reliable conflict handling and background synchronization.

## Build

Open this project in Termux from the repository root and run:

```sh
gradle --no-daemon assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`

The project targets API 36 and compiles against API 37. It uses Android Gradle Plugin 9.4.0 (Gradle 9.6+ and JDK 17+).
