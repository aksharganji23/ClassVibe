# Changelog

All notable changes to ClassVibe. Versions follow `MAJOR.MINOR.PATCH`.
The release workflow copies the section for each tag into the GitHub Release notes.

## [2.2.0] – Holiday Mode 🏖️❄️

### Added
- 🏖️ **Semester break mode** – after the semester's last working day *and* its end-term / lab exams, ClassVibe goes quiet: no class, morning, weekend or leave-home notifications. Just **one note a week** ("🏖️ Semester break – college reopens Mon, 4 Jan (12 days)") and a break card on Today. Exam and training reminders still come.
- 📅 **Reopening day** is read from the semester calendar (first teaching day after orientation / "commencement of even semester"), or set it yourself in ⚙️ → 🏫 Semester → College reopens.
- 🎒 On reopening day the new semester starts automatically (timetable reminders come back) and Today asks if you have a new timetable.
- 📅 Calendar grid starts the week on **Sunday** (switch to Monday in ⚙️ → 📅 Semester calendar).

### Changed
- ❄️ **Realistic snow** – 150 mostly tiny flakes in three depths (far ones small and faint, near ones softly blurred), a few turning six-point crystals, individual flutter and wind gusts. **Swipe and the flakes near your finger are blown your way.** Snow on the dock and cards is now an uneven drift with a soft shadow and sparkles.

## [2.1.0] – Roast Season 🔥❄️

### Added
- 🎯 **New placement training block** 7–23 Dec 2026 (Mon–Sat) + 🎯 final exam on 24 Dec; Day 1 marked done. Existing users are moved over automatically.
- 🐍/☕ **Training track** – asked once (Python or Java) with your classroom; reminders roast your language.
- 💻 **Daily LeetCode nudge** during training (tap → opens LeetCode).
- 🚌 **Hosteller / day scholar** – day scholars get "leave in 10 min" and "leave now" on college days.
- 🔥 **220+ new roast lines** (Tenglish, Hinglish, savage) for every reminder time; roasts win 2 of 3 picks in *Mix*.
- ❄️ **Winter snow** – falling snow that piles up on the dock and cards (1 Dec – 15 Jan, switch in Appearance).
- 📎 **Attach original** calendar file once, without re-importing.
- 🧪 Test buttons for the LeetCode nudge and leave-home reminder.

### Changed
- ⚡ Faster and smoother: calendar PDFs are read page by page, big photos are shrunk first, already-read files open instantly, and all background work runs off the main thread.
- 🛡️ Safer: class-update links are validated and cleaned, imports are size-capped, updates only from GitHub (HTTPS, safe file names), backups skip queued feedback, website CSP, feedback script blocks spreadsheet formulas and per-phone spam.

### Removed
- 👩‍🏫 Teacher mode (ClassVibe is for students).
- 📌 The pinned "next class / No more classes" notification.
- The duplicate "View / update calendar" button in Settings (use the 📅 Calendar tab).

## [2.0.0] – ClassVibe 2.0 🎓

### Added
- 👩‍🏫 **Teacher mode** – asked once ("Who's using ClassVibe?"), changeable in ⚙️ → I am a…. Labels become "Today's teaching", "Taken / Not taken", "Classes taken"; the bunk planner and placement-training question are hidden.
- 🗣️ **Telugu and Hindi** app language (dock, Today, statuses, settings, stats). Funny lines keep their Tenglish/Hinglish styles.
- 📢 **Tell my class** (class card menu): share "class cancelled", "room changed" or an announcement as a WhatsApp-friendly link (`…/u.html#code`) or QR. Classmates tap → ClassVibe opens → Apply. Announcements show on Today.
- 👯 **Bunk buddy** (⚙️ → Timetables): paste a friend's shared timetable or pick a saved one – see when you're both free, only you, or only them.
- ⌚ **Smartwatch actions**: reminders now carry "✅ I'm here" (5 min before / at start) and attended/missed buttons that show on Wear OS watches.

- 🧹 **Auto-clean update files** – after an update installs, its downloaded APK is deleted (app folder and Downloads › ClassVibe), along with older leftover APKs and failed or half-finished downloads. A verified update that's still waiting to be installed is kept.

### Fixed
- 💬 Feedback reached the Google Sheet only the first time. Now it is sent immediately, Google's reply is checked, and you see ✅ Sent / 📥 queued / ⚠️ error. Failed sends retry in the background.

## [1.9.0] – Daily Helper 🧭

### Added
- **📅 Calendar tab** (appears after you import a semester calendar) – month view with colour-coded days (holidays, exams, ⏸️ no-class slots, 🔄 swapped days), today highlighted, tap a day for details, "coming up" summary. **📄 View original** opens the calendar exactly as your college sent it (PDF/photo inside the app with pinch-zoom; Excel/CSV in Sheets/Excel).
- **📝 Exam timetable upload** – before each exam week (from the semester calendar) ClassVibe asks for the exam timetable (Today card, Exams tab and a reminder 10, 5 and 2 days before). Upload the PDF/photo/Excel/CSV; it finds your subjects (even "AI & DL", "Software Engg.", codes), dates and times (FN/AN, 9:30–12:30) and adds subject-wise exams with countdowns, evening-before and exam-day reminders.
- **🚶 Leave-now reminder** – set your travel time; get "leave now" before the day's first class.
- **📳 Vibrate during class** – phone goes on vibrate when a class starts and back to normal after (stays on vibrate between back-to-back classes).
- **📍 Room changed today** – from a class card's ⋮ menu; reminders, widget and lock screen use the new room for that day only, with an option to share it with classmates.
- **📌 Next class on the lock screen** – a quiet pinned notification (now / next class + room) and a **⚡ Quick Settings tile** "Next class".
- **🗂️ Multiple timetables** – keep next semester's, lab batch A/B or a friend's timetable and switch in Settings; attendance stays with each.
- **⚡ One-tap edition** – a second APK (`ClassVibe-OneTap-vX.Y.Z.apk`) that installs its own updates and reopens. The standard edition stays Play-Protect friendly. Same app and data – switch any time by installing the other one.

### Changed
- **📦 Much smaller app** – the text and QR readers now come from Google Play services instead of being packed inside the APK, and emulator-only (x86) code is dropped. The first photo/PDF scan after installing needs internet once.
- **Dock** – pages slide live with your finger; the highlight "clicks" onto each tab with the vibration exactly as it lands.
- **Swapped working days** now also get class reminders (alarms follow the calendar's day swaps).
- Settings: clearer automatic Google Drive backup; your own funny messages are under Settings → Messages.

## [1.8.1] – Calendar fix 🩹

### Fixed
- **Semester calendar missed days** (e.g. end-term exams showed only until 2 Dec instead of 5 Dec). On phones, text recognition often reads dates glued to table lines or the day name ("03-12-2026|", "O3-12-2026", "04-12-2026Fri"); those rows were merged into the day before. Dates are now read tolerantly, checked against the Day column and the day-by-day order, and each PDF page uses its own column positions. **Re-upload your calendar** (⚙️ → 📅 Semester calendar) to get the corrected days.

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
