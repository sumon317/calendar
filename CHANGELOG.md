# Changelog

All notable changes to calendar are documented in this file. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), versioning is
semver-ish, and every entry corresponds to a GitHub release.

## [Unreleased]

## [1.1.7] — 2026-12-27

### Changed

- Improved responsive layouts and scrolling across agenda, month and timeline
  views, alarms, settings, backup, editor, color picker, and widget screens.
  Agenda now places multi-day events on each covered day and preserves the
  reader's position when earlier days load.
- Backup/export and editor dialogs retain their state across recreation, and
  time, recurrence, and color pickers adapt to smaller screens and font scales.

### Fixed

- Scaled the adaptive launcher icon artwork into the circular-mask safe zone so
  circular launchers (such as Trebuchet circle icons) no longer clip the corners
  or binder pins; added a dedicated monochrome layer for themed icons.
- Search now excludes deleted events, honors local calendar colors, handles
  providers without newer calendar columns, and improves result limiting after
  calendar filtering.
- Corrected agenda midnight labels and scroll anchoring, timeline scroll height,
  alarm rotation and edge-to-edge layout, and backup folder-permission handling.

## [1.1.6] — 2026-12-12

### Added

- Full Calendula feature set (see `plan.md` for the inventory): week / 3-day
  / day timelines with visible hours, hour height and pinch zoom, hour
  lines/grid, dimmed past events, current-time line and long-press drag
  drafting; configurable multi-day view, week numbers (off/automatic/ISO/US)
  with tap-to-open, any week start day, run-of-days selection in month,
  jump-to-date, navigation drawer with per-view calendar hiding, account
  hide/show and calendar groups, and spring view transitions.
- Event editor and details: guests from contacts, invitation replies,
  per-event colour and time zone pickers, availability/visibility/status,
  duplicate, move/copy between calendars, drag-to-reschedule with undo,
  long-press copying, tappable phone numbers and rendered links, conflict
  prompt on external changes, multi-select delete in search, and default
  duration / default calendar / title-focus settings.
- Recurrence picker with custom intervals, weekday selection, until/count
  endings, live summary, next-dates preview and monthly-by-weekday rules.
- Reminders: more presets, reminders at a set time, per-calendar
  notification channels and sounds, per-calendar all-day reminder times
  and default reminders, full-screen alarm with ringing, custom snooze,
  one updated notification per event, daily summary, link/Maps actions,
  and no reminders for declined invitations.
- Nine home-screen widgets (Agenda, Month, Month + day, Today, Upcoming,
  Week strip, Countdown, Date, Quick add) with per-widget settings and live
  previews, editing from Settings → Widgets & tiles, a Quick Settings
  "New event" tile and a launcher shortcut.
- iCalendar: single-event share, opening/importing mislabelled files with
  a review screen and duplicate skipping, bulk import, selected-calendar
  export, exception occurrences (`RECURRENCE-ID`) kept on import and
  export, automatic local backups and a settings backup/restore.
- Calendars: create local calendars, contact-date calendars, hide per
  view, read-only/unsynced marking and a custom colour picker.
- Platform: intent handling for calendar links, "add to calendar", shared
  text/files and selected text; per-app language (Android 13+) with a
  locale configuration; launcher name and plain-icon choices; default
  calendar app role; expressive motion and haptic settings; 12/24-hour
  setting; custom fonts; an opt-in local crash log, a licences screen and
  a six-step setup wizard. All user-facing text now lives in string
  resources (English only; translations can be dropped in as resource
  files).

### Fixed

- Fixed the views-in-switcher chips wrapping mid-word (Agenda) and the confusing battery-optimisation status label (“Not optimised” → “Ignored”).
- Single-occurrence edits and imported exception occurrences of local
  series: the system provider only expands exceptions correctly for series
  carrying a sync id, which local calendars never receive, so other
  occurrences silently vanished. Local series are now given a sync id when
  created or first exceptioned.

## [1.1.3-beta] — 2026-11-18

### Fixed

- Fixed calendar enable/disable toggles in Settings: resolved coroutine state flow synchronization where `distinctUntilChanged()` suppressed manual refresh emissions, preventing switch state updates.
- Added optimistic UI updates for instant, lag-free switch toggling.
- Made entire calendar card surface toggleable with `Modifier.toggleable` and `Role.Switch` for effortless touch and accessibility support.

## [1.1.2-beta] — 2026-11-18

### Added

- Comprehensive **Appearance & Themes** customization:
  - 4 Theme Modes: System, Light, Dark, and battery-optimized pitch-black OLED.
  - 7 aesthetic Color Palettes: Dynamic Material You (Android 12+), Nordic Frost, Catppuccin, Everforest, Tokyo Night, Rosé Pine, and Warm Paper.
  - Interactive visual swatch previews with live reactive app recomposition.
  - Persistent theme mode and palette preferences across app restarts.
- Dedicated **Settings** screen with dedicated sections for Appearance, Google Calendar Sync, Device Calendars, and Permissions.
- Per-calendar enable/disable switches with bulk "Enable All" and "Disable All" controls.

### Changed

- Replaced hardcoded version labels with dynamic `BuildConfig.VERSION_NAME`.
- Optimized Compose state primitive allocations in dialogs using `mutableLongStateOf`.
- Upgraded SharedPreferences updates to idiomatic Android KTX `prefs.edit { ... }`.

## [1.1.1-beta] — 2026-11-18

### Added

- Direct integration with Android's system Calendar Provider (`CalendarContract`), replacing isolated Room storage with full two-way device calendar synchronization.
- Live real-time change detection via `ContentObserver`: changes made in Google Calendar, other calendar apps, or on the web update the app immediately.
- Google Calendar integration: connect Google accounts via Android system account picker, enable auto-sync, and trigger manual expedited cloud syncs.
- Calendar picker and filtering: view all calendars at once or filter events by a specific local or Google calendar with color indicators.
- Comprehensive Add/Edit Event dialog supporting title, description, location, calendar selector, start and end dates/times, all-day toggle, and reminder notifications.
- In-app permission handling for `READ_CALENDAR` and `WRITE_CALENDAR`.

### Changed

- Renamed app name and launcher label to `calendar`.
- Migrated namespace and package from `com.sumon.calc` to `com.sumon.calendar`.
- Removed deprecated Room database and KSP plugin, simplifying dependencies and build toolchain.

## [1.1.0] — 2026-10-31

### Added

- Outlined ring marking "today" on the grid, so the current date is
  identifiable at a glance even when another day is selected.
- The month name and year in the header are now separately tappable and
  open scroll-and-tap lists (months of the shown year; years 1900–2100).
- A "Today" button that appears whenever the calendar is not showing
  today; tapping it returns to today's month and selects today's date.

## [1.0.0] — 2026-10-31

First public release: a simple, local-only calendar app for Android.

### Added

- Month grid with a today marker, day selection, per-day event dots and
  month navigation (previous/next), following the device locale's week start
  (Sun-start for `en_US`).
- Persistent local events via Room: title + date + optional time, with no
  time meaning all-day. Data lives on-device only — no accounts, no sync,
  no calendar permissions.
- Full add/edit/delete flow from a single FAB-triggered dialog: tap event
  rows to edit, Material date + time pickers (honouring the device 12/24-h
  setting), Save guarded until the title is non-empty.
- Day section under the grid lists the selected day's events as
  click-to-edit cards, with an empty-state hint.
- Material 3 UI with dynamic colour (Android 12+), full dark- and
  light-mode support, and content descriptions for accessibility.

### Internal

- Kotlin 2.1 / Jetpack Compose (Material 3) / Room 2.7 / AGP 8.10 toolchain.
- Unit-tested month-grid logic (week padding, locale week-start handling).
- CI pipeline on GitHub Actions: Gradle wrapper validation, Android lint,
  unit tests and debug + release assembly on every push and PR to `main`.
- Tag-triggered release pipeline: lint + tests gate, release-key signing via
  encrypted repo secrets, GitHub Release published with the attached APK and
  notes taken from the annotated tag.

### Licence

- GNU GPL v3 (or later) — see `LICENSE`.
