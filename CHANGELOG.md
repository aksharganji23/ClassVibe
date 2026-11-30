# Changelog

All notable changes to ClassVibe. Versions follow `MAJOR.MINOR.PATCH`.
The release workflow copies the section for each tag into the GitHub Release notes.

## [1.8.0] – Smart Semester 📅

### Added
- **📅 Semester calendar import** – asked once (and in ⚙️ Settings). Upload your college's day-wise academic calendar as a PDF, photo, Excel (.xlsx) or CSV; it's read on your phone. ClassVibe finds holidays, weekend breaks, mid/end-term and lab exam weeks, the first and last teaching days, "no classes from 11 AM to 5 PM" slots and swapped working days ("in lieu of …"). Review every day (🟢🟡🔴), fix anything, save – then reminders skip holidays and exam days, attendance uses the real semester dates and the Today screen shows heads-ups like "🏖️ Tomorrow: Diwali" or "📝 Mid-Term Exams start in 3 days".
- **💬 Feedback** – rating, feedback and an optional 💡 feature suggestion, sent straight to the developer's Google Sheet (works offline, sends later).
- **🎒 Exam-day mode** – one morning notification with subject, time, room, "reach by" time and a carry checklist (hall ticket, ID, calculator for maths/stats, record for lab exams…). Slip tests get it too.
- **☀️ Smarter morning summary** – day shape ("4 classes · 9:30 – 16:30 · 1 lab · 1 free period"), today's exams, labs marked 🧪 and a "🎒 Carry today" list.
- **1000+ messages** – 470 new Tenglish & Hinglish lines written for every moment: lecture, lab, tutorial, starting now, 5 min, 10–20 min, 30+ min, class ending, next class in another block, mornings, afternoons, Mondays, Fridays, low attendance, streaks, every exam type, morning summary and weekend prep.
- **Dock size** setting (Compact / Normal / Large).

### Changed
- **Dock rebuilt** – every tab exactly the same width, the highlight fits inside the dock with an equal gap all round, icon + name centred and always visible, darker frosted glass so text behind doesn't clash, fits every screen width. **Slide your finger along the dock** – the highlight follows and lands on the tab you let go on (with a little vibration per tab).

## [1.7.0] – Placement Ready 🎯

> 1.6.0 was skipped (an accidental tag of the 1.5.0 code). If your phone shows 1.6.0, this update installs normally over it.

### Added
- **🎯 Placement training** – ClassVibe asks once whether you're in placement training (change it any time in ⚙️ Settings). If yes, the 18-day training calendar is added, a **Training tab** appears in the dock with every day listed and the next one highlighted (countdown, progress, ✅ attended / ❌ missed), and you get a reminder the evening before (8 PM) and an hour before each session. Days, times, topic and venue are editable; add or delete days, or restore the defaults.
- **Exam duration** – each exam has a length (defaults by type: semester 3 h, mid 1.5 h, lab 3 h…). Once it's over it shows **✅ Done**, moves to Past and Today shows the next exam.
- **"⬇️ Update now"** button on the new-version notification; you're notified **once per version**, also when you open the app.
- **"Can't install?"** help on the website and README.

### Changed
- **Smart 🔔 test** – no menu: it tests what you're looking at. Today/Timetable → next class, Exams → next exam, Stats → class-ending (attendance), Training → next training day.
- **The dock never hides** and the content scrolls clear above it; cleaner selected tab (no underline, the section name always centred).
- **App icon** – the calendar is smaller with more space around it.
- **Updates no longer use the "Install unknown apps" permission** (this is what made Play Protect say "Harmful app blocked"). The verified update is saved to Downloads/ClassVibe – tap it to install with Android's installer.

## [1.5.0] – Glass Dock 🧊

### Added
- **Floating glass dock** – the four tabs moved to an iPhone-style dock at the bottom: frosted see-through look, a glowing pill that slides between tabs (and follows your swipe), icon bounce with a light haptic tick, and it hides while you scroll down.
- **Dock transparency slider** (Settings → 🎨 Appearance) with a live preview.
- **Test any notification** – the 🔔 button and Settings now ask what to test: class reminder, class-ending (✅/❌ – nothing is saved), exam countdown or morning summary.

### Changed
- **Settings sections open one at a time** (accordion) with smooth expand/collapse, a rotating arrow and the opened section scrolled into view.
- Smoother page transitions when swiping between tabs.
- Test notifications have their own group, so they never mix with real class or exam reminders.

## [1.4.0] – Roll Call 📋

### Added
- **Edit attendance per subject** (Stats → ✏️): enter classes attended/held before using the app, and fix or remove single ✅/❌ marks. Every timetable subject now has a card.
- **Time left in class reminders** – titles like "⏳ In 57 min: Algorithms", a live countdown in the notification, and it disappears when the class ends.
- **Full-screen QR** – "📱 Show to scan" shows a plain, bright code that another phone's camera reads easily.
- QR sharing shows **counts** next to each item (e.g. "23 classes", "none") and explains exactly why there's nothing to share.

### Changed
- **One QR for everything** – a new compact format (Base45, QR alphanumeric mode) fits a full timetable + exams in a single, less dense code. Parts are used only for very big selections. Old ClassVibe QR codes still import.
- **Notifications stack** instead of replacing each other (test reminders too), grouped under ClassVibe.
- "Update available" disappears once that version is installed; release notes show as clean text.
- The "Today's classes" card's gradient fills the whole card.
- Home-screen widget is now just called "ClassVibe".

## [1.3.0] – Smooth Operator 🛼

### Added
- **One-tap updates** – tap Update, watch the progress, tap Update once in Android's box (Android 12+: often no tap at all); a "✅ Updated – tap to open" notification follows. Needs "Install unknown apps" (asked once).
- A copy of every downloaded update is kept in **Downloads/ClassVibe/**.

### Changed
- **Update checks work on busy Wi-Fi** – the app reads `version.json` from the website first, then the `releases/latest` page, then the GitHub API. Clear messages instead of "GitHub answered 403".
- **Every APK has its version in the name** (`ClassVibe-v1.3.0.apk`) – website, GitHub Releases and in-app downloads. The plain `ClassVibe.apk` is gone.
- **New app icon** – the original calendar ⚡ logo in ClassVibe blue (#0055A4).
- Website shows the new logo, reads `version.json`, and its QR code opens the website.
- Shorter README.

## [1.2.0] – Sharp Eye 🔍

### Added
- **App shortcuts** – long-press the icon: 🔔 Next class, 📅 Today & attendance, 📝 Add exam, 🧮 Bunk planner.
- **Export to calendar (.ics)** – classes (odd/even aware, until semester end), exams, holidays, optional calendar reminders.
- **QR sharing** – choose what to share (classes by day, exams by type, holidays, semester dates, subjects, attendance off by default), funny QR themes (Classic, Neon, Cute, Savage) with captions and a ⚡ badge, multi-part QR for big timetables. Scanning **only adds**: existing items never change, duplicates are skipped, clashes are shown with "add anyway".
- **Bunk planner** – attendance % calculator, "can I skip N?", day planner (is skipping a date safe?), safe-days finder, target 65–85 %.
- **Download website** on GitHub Pages and a permanent `releases/latest/download/ClassVibe.apk` link.
- **Editable exam reminder schedules** per exam type.
- 👍/👎 buttons right on class & exam notifications.
- **Phone cloud backup** toggle (Android backup to your Google account).
- Searchable **subject picker** with colour dots; exams show "(not in timetable)" for other subjects.

### Changed
- **4 tabs** instead of 6: Today, Timetable, Exams, Stats. Settings moved to the ⚙️ icon, Import to "＋ Import" on the Timetable tab.
- **Sharper OCR**: shadow & glare removal for photos, vertically merged cells (2-hour labs in time × day grids), auto-crop to the detected table, camera tips before taking a photo (no camera permission needed).

## [1.1.0] – Launchpad 🚀

### Added
- **Settings page** with expandable sections and **multiple reminder times** per class (start, 5, 10, 15, 20, 30, 45, 60 min).
- **Light (default) & dark themes** – white + #0055A4 + orange / black + #0055A4 + #5AA2F0; first-launch theme picker; "Follow phone" option.
- **Exam planner** (semester, mid, lab, slip test, quiz, viva, assignment, custom) with smart countdown schedules, subject/room/time dropdowns from the timetable, "Save & add another", exam-week mode and CSV import.
- **Weekend prep** summaries every Saturday/Sunday (configurable days, times, look-ahead).
- **Swipe between tabs**; Timetable **auto-scrolls to today**; new **grid view**.
- **Attendance tracker** (Today cards + notification buttons) with 75% warnings, "can miss / need to attend" and streaks; **Stats** tab.
- **Home-screen widget** (Now / Next / nearest exam).
- **Holiday mode**, "class cancelled today", **free-period finder**.
- **Class-ending nudge** incl. "next class is in another block" alert; **morning summary**.
- **620 messages** with 6 styles (Classic, Savage, Motivational, Tenglish, Hinglish, Plain), per-category no-repeat, your own messages, 👍/👎 ratings, festival lines.
- **High-accuracy screenshot import**: crop/rotate, deskew, contrast enhancement, table grid detection, merged-cell (2-hour lab) support, two-pass OCR, fuzzy auto-correction incl. initials (AIDL → Artificial Intelligence and Deep Learning), learned corrections, 🟢🟡🔴 review with image comparison and grid preview, multi-screenshot merge, camera capture, CSV templates.
- **Backup & restore** (JSON), CSV export, share, **QR code**.
- **Odd/even weeks** and semester start/end dates.
- **In-app updates** from GitHub Releases (on open + every 8 h + manual), SHA-256 and signature verification, beta channel, skip version.
- GitHub Actions: build on every push, signed release APK on every tag.

### Changed
- Database v2 (keeps your v1.0 timetable via migration).
- Release builds are minified and signed with your own release key.

### Security / privacy
- No accounts, ads or analytics; only optional network use is the GitHub update check.
- No high-risk permissions; cleartext traffic disabled; immutable PendingIntents.

## [1.0.1] – Spark ⚡
### Fixed
- Test notification now uses the current or next class.

## [1.0.0] – Spark ⚡
- First release: CSV/OCR import, Today & Timetable screens, funny 10-minute reminders, reboot persistence.
