# plan.md — bring every Calendula feature to `calendar`

Source of truth for the feature inventory: **Calendula: Calendar** by Jean-Luc
Makiola (MIT, v2.25.1) — <https://codeberg.org/jlmakiola/calendula>,
[CHANGELOG](https://codeberg.org/jlmakiola/calendula/src/branch/main/CHANGELOG.md),
[F-Droid](https://f-droid.org/en/packages/de.jeanlucmakiola.calendula),
[official site](https://jeanlucmakiola.de/work/calendula).

Legend for the "Start" column: **yes** = already worked before this plan,
**partial** = some of it existed, **no** = missing. The "Status" column is
updated as work lands.

**Status: complete (2026-12-12).** Every item below is implemented; see
§4 for what was verified on-device. The only Calendula feature not
carried over is VTODO (tasks) import — see §2.

## 1. Feature inventory

### Views & navigation

| Feature | Start | Status |
|---|---|---|
| Month, Week, Day, Agenda views + switcher | yes | existed |
| Split month view with day list; full-page vs split | yes | existed |
| Swipe pager for Day / Week / Month | yes | existed |
| Swipe up from full month to split agenda | yes | existed |
| **Three-day / configurable multi-day view** | no | done |
| **Views morph into each other (spring motion)** | no | done |
| **Predictive back** for overlay screens | no | done |
| **Tap week number to open that week** | no | done |
| **Week numbers (off / automatic / ISO / US)** | no | done |
| **Start week on any day (or locale default)** | no | done |
| **Long-press month day + drag selects a run of days** | no | done |
| **Jump to date** (drawer + top-bar date tap) | no | done |
| **Today button shows the date; optional Today button in toolbar** | partial | done |
| **Default view; view used for external date taps** | no | done |
| **Navigation drawer**: View section, jump-to-date, hide/show accounts, groups | no | done |
| **Visible hours** (timeline marks events outside them) | no | done |
| **Hour height + pinch zoom + "fit whole day"** | no | done |
| **Hour lines vs hour grid** | partial | done |
| Current-time line | yes | existed |
| Tap empty slot to create event | yes | existed |
| **Long-press empty slot to draft event** | no | done |
| **Agenda scrolls back in time; "always show today" option** | no | done |
| Year range 1600–2399 in pickers | no | done |

### Events

| Feature | Start | Status |
|---|---|---|
| Create / edit / delete; title, notes, location, all-day, calendar, reminders | yes | existed |
| **Guests (attendees) add/remove, incl. from contacts** | partial (read-only list) | done |
| **Reply to invitations from event details** | no | done |
| **Per-event colour** | partial (stored, no picker) | done |
| **Per-event time zone with searchable picker** | no | done |
| **Availability, visibility, status fields in the editor** | partial (model only) | done |
| Cancelled / tentative marked; declined struck through | partial | done |
| Unanswered invitations shown as outline | partial | done |
| **Duplicate event** | no | done |
| **Move / copy event to another calendar** | partial | done |
| **Drag to reschedule with undo; setting to disable; recurring asks which occurrences** | no | done |
| **Drag all-day events between days / into the grid to make timed** | no | done |
| **Long-press to copy title / location / description** | no | done |
| **Tap phone number to call; HTML descriptions rendered** | no | done |
| Tap location to open in Maps | yes | existed |
| Search by title, location, description | yes | existed |
| **Multi-select delete in search** | no | done |
| **Dim past events (setting)** | no | done |
| **Default event duration, global and per calendar** | no | done |
| **Default calendar for new events** | partial | done |
| **Title-field focus setting** | no | done |
| Event details show status, availability, access, roles, time zone | partial | done |
| **Conflict prompt before overwriting an externally changed event** | no | done |
| **Create event from shared / selected text; "Add to calendar" target; other apps create events; open event into editor** | no | done |
| **Be able to open event into editor** | no | done |

### Recurrence

| Feature | Start | Status |
|---|---|---|
| Presets: daily / weekly / monthly / yearly | yes | existed |
| **Custom intervals, weekday picker, end conditions (until / count) in the picker** | partial (no UI) | done |
| **Redesigned picker with live summary** | partial | done |
| **Next-dates preview** | no | done |
| **Monthly by weekday position ("every 2nd Tuesday")** | no | done |
| Save recurring edits: this / this and following / all | yes | existed |
| Delete this / this and following / all | yes | existed |

### Reminders & notifications

| Feature | Start | Status |
|---|---|---|
| App delivers its own reminders; permission onboarding | yes | existed |
| Reminders editor | yes | existed |
| **More presets: 2–5 days, 2–3 weeks** | no | done |
| **Reminders at a set time ("1 day before at 20:00")** | no | done |
| **Per-calendar notifications: switch, sound, channel** | no | done |
| **Per-calendar all-day reminder time; multiple default reminders per calendar** | no | done |
| **Full-screen reminders with alarm-style ringing; default alert style** | no | done |
| Snooze / dismiss on notifications | yes | existed |
| **Custom snooze duration** | no | done |
| **One notification per event, updated per reminder** | no | done |
| **Daily summary notification** | no | done |
| **Open link / Open in Maps actions on reminders** | no | done |
| **Declined meetings get no reminders** | no | done |
| **All-day reminders show firing day; today / tomorrow wording** | no | done |

### Widgets & tiles

| Feature | Start | Status |
|---|---|---|
| **Agenda widget** | no | done |
| **Month widget (event bars, multi-day spanning, "+N" overflow, page months)** | no | done |
| **Month + day widget** | no | done |
| **Today widget ("Nothing left today" + tomorrow's first event)** | no | done |
| **Upcoming widget (2×2)** | no | done |
| **Week strip widget (4×1)** | no | done |
| **Countdown widget (next event or a chosen one)** | no | done |
| **Date widget (1×1)** | no | done |
| **Quick add widget (1×1)** | no | done |
| **Per-widget settings with live preview: background, opacity, theme, calendars, text size, range** | no | done |
| **Edit widgets later from Settings → Widgets & tiles** | no | done |
| **Quick Settings tile "New event"** | no | done |
| **"New event" launcher shortcut** | no | done |

### .ics import / export, backups

| Feature | Start | Status |
|---|---|---|
| Export calendars to .ics | yes | existed |
| Import .ics | yes | existed |
| **Share single event as .ics** | no | done |
| **Open / import .ics including mislabeled attachments; single-event review; duplicate skipping** | no | done |
| **Bulk import (multiple files / shared text)** | no | done |
| **Export selected calendars** | no | done |
| **Imports keep deleted occurrences, colours, guests, calendar choice** | no | done |
| **RDATE kept on import** | no | done |
| **Automatic backup of local calendars to .ics (after changes, one file per calendar)** | no | done |
| **Settings backup / restore** | no | done |

### Calendars & sync

| Feature | Start | Status |
|---|---|---|
| Local device-only calendars | partial (implicit only) | done |
| **Create local calendar (name + colour)** | no | done |
| Synced calendar listing | yes | existed |
| Turn calendar off app-wide | yes | existed |
| **Hide calendars per view** | no | done |
| **Hide / show account in drawer** | no | done |
| **Calendar groups for drawer filtering** | no | done |
| **Contact birthdays / anniversaries / other dates as calendars (read-only on contacts)** | no | done |
| Sync now | yes | existed |
| **Mark read-only / unsynced calendars** | no | done |
| **Custom colour picker with recent colours** | no | done |

### Settings, UI & platform

| Feature | Start | Status |
|---|---|---|
| Theme, dynamic colour, palette presets | yes | existed |
| Black AMOLED / OLED theme | yes | existed |
| **Material 3 Expressive motion (spring-based)** | no | done |
| **Haptic feedback (setting)** | no | done |
| **12 / 24-hour format (system / 12 / 24)** | no | done |
| **Per-app language (Android 13+) + `localeConfig`** | no | done |
| **Custom fonts (typeface choice)** | no | done |
| **App name choice + plain launcher icon** | no | done |
| **Quick-switch pill customisation (choose visible views)** | no | done |
| **Default calendar app (system role request)** | no | done |
| Grouped-card Settings | yes | existed |
| **Opt-in crash log (local, shareable)** | no | done |
| **Open-source licences screen** | no | done |
| **Setup wizard (permissions → notifications → backup → start view)** | partial (banner only) | done |
| **Ensures a writable calendar exists** | yes | existed |
| **Localization infrastructure** (all UI text in string resources) | partial | done |

### Privacy

| Feature | Start | Status |
|---|---|---|
| No INTERNET permission, no telemetry, no accounts | yes | existed |

## 2. Decisions where a 1:1 copy does not fit

- **Tasks on import (VTODO).** Android's system calendar provider
  (`CalendarContract`) has no table for tasks. There is nothing to import a
  VTODO into without adding a private database, which this app deliberately
  removed (see CHANGELOG 1.1.1). Not implemented; everything else from
  `ics` import (EXDATE, RDATE, colours, guests, exceptions) is.
- **Opt-in crash reporting.** Calendula reports to a backend over the
  network. This app ships without the INTERNET permission, which is its
  defining privacy trait, so the equivalent is an opt-in local crash log the
  user can inspect and share manually.
- **Translations.** Calendula's 16 languages are volunteer translations made
  in Weblate. All UI text is moved into string resources and per-app language
  selection is wired up, so translations can be dropped in as
  `values-<lang>/strings.xml` files. No translation files are shipped here.
- **Reminders "at a set time".** The provider's reminders table only stores
  minutes-before, so the exact rule is kept app-side and a closest-minutes
  row is written to the provider so other calendar apps still show it.

## 3. Implementation order

1. **Foundation** — typed settings store (`AppSettings`), string resources,
   manifest, new dependencies (Glance).
2. **Recurrence** — richer rule model, monthly-by-weekday, next-dates preview,
   unit tests.
3. **Repository** — time-zone-aware writes, attendees, reschedule, duplicate,
   copy/move, invitation reply, calendar colours, local calendar creation,
   ICS v2 (EXDATE / RDATE / colours / guests / exceptions), contact events.
4. **Reminders** — multi-alarm scheduler, per-calendar channels and sounds,
   set-time reminders, full-screen alarm, daily summary, notification actions.
5. **Views** — shared timeline (day / multi-day / week), month week numbers,
   run-of-days selection, jump-to-date, drawer, agenda history, view morphing.
6. **Event editor & details** — full form, recurrence dialog, drag with undo.
7. **Search** — multi-select delete.
8. **Widgets, tile, shortcut.**
9. **ICS UI, backups, settings backup.**
10. **Settings screen, calendar management, setup wizard.**
11. **Intents / platform integration**, final build, tests, on-device check.

## 4. Verification

Done, 2026-12-12. `./gradlew :app:assembleDebug :app:testDebugUnitTest
:app:lintDebug` passes with no errors (45 unit tests, 0 failures; lint
warnings only). Unit tests cover: recurrence rules (incl.
monthly-by-weekday, occurrence preview, series splitting), ICS
parser/writer (EXDATE, RDATE, colours incl. Apple RGBA and CSS names,
guests, exception round-trips, foreign calendars), week numbers, month
grid, settings serialisation (preference codecs, settings backup),
reminder trigger computation and theme configuration.

Exercised on the `openfile_api37` emulator (Pixel 7, API 37), with
screenshots: setup wizard (all six steps, calendar + notification
permissions), month / week / 3-day / day / agenda views, event creation,
event details, single-occurrence edit ("only this event"), weekly
recurrence creation, search, `content://com.android.calendar/time/…`
deep link, ICS import review + import (a series with a moved and a
cancelled occurrence), ICS export (file inspected: series, both
exceptions with `RECURRENCE-ID`, cancelled status), settings sections
(incl. palettes, backup, general, about), licences screen, widgets
screen with live previews, pinning the Agenda widget to the home
screen, widget configuration (background change saved), and the placed
widget opening its event.

Found and fixed during the device pass: the system provider expands
exceptions of a series only when the series carries a sync id, which
local calendars never get — inserting an exception for a local series
silently dropped its other occurrences from the Instances table. Local
series now receive a sync id (written with sync-adapter parameters)
when they are created or first gain an exception.

Not exercised live (implemented and covered by unit tests / lint, but
no on-device run): Quick Settings tile addition, the full-screen alarm
firing while the app is in the foreground, drag-to-reschedule and
long-press drag drafting in the timeline, and the remaining eight
widget types placed on a home screen (their previews render in the
widgets screen and all nine providers are registered).
