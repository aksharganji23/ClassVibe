/**
 * ClassVibe feedback → Google Sheet
 *
 * 1. Create a Google Sheet (e.g. "ClassVibe Feedback").
 * 2. Extensions → Apps Script → delete everything → paste this file → change SECRET below → Save.
 * 3. Deploy → New deployment → type "Web app" → Execute as: Me → Who has access: Anyone → Deploy → Authorise.
 * 4. Copy the Web app URL (https://script.google.com/macros/s/…/exec).
 * 5. GitHub repo → Settings → Secrets and variables → Actions → New secret:
 *      FEEDBACK_URL = that URL
 *      FEEDBACK_KEY = the same text as SECRET below
 * 6. Push a new version tag – the app's 💬 Send feedback now writes rows into the sheet.
 */
const SECRET = 'change-me-to-something-random';
const HEADERS = ['Time', 'Rating', 'Feedback', 'Feature suggestion', 'Name / email', 'App version', 'Android', 'Phone'];

function doPost(e) {
  try {
    const data = JSON.parse(e.postData.contents || '{}');
    if (data.key !== SECRET) return out({ ok: false, error: 'bad key' });

    // Spam guards: max 5 per phone and 60 in total per 10 minutes.
    const cache = CacheService.getScriptCache();
    const phone = 'p_' + Utilities.base64Encode(Utilities.computeDigest(
      Utilities.DigestAlgorithm.SHA_1, String(data.device || '') + '|' + String(data.android || ''))).slice(0, 20);
    const mine = Number(cache.get(phone) || 0);
    const count = Number(cache.get('n') || 0);
    if (mine >= 5 || count >= 60) return out({ ok: false, error: 'busy' });
    cache.put(phone, String(mine + 1), 600);
    cache.put('n', String(count + 1), 600);

    const sheet = SpreadsheetApp.getActiveSpreadsheet().getSheets()[0];
    if (sheet.getLastRow() === 0) {
      sheet.appendRow(HEADERS);
      sheet.getRange(1, 1, 1, HEADERS.length).setFontWeight('bold');
      sheet.setFrozenRows(1);
    }
    // 🛡️ Text starting with = + - @ would run as a spreadsheet formula (e.g. =IMPORTXML(...) could
    // send other rows to a stranger's website). A leading ' makes Sheets show it as plain text.
    const clip = (s, n) => {
      const t = String(s || '').replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, '').slice(0, n);
      return /^[=+\-@\t\r]/.test(t) ? "'" + t : t;
    };
    sheet.appendRow([
      new Date(),
      Number(data.rating) || '',
      clip(data.feedback, 2000),
      clip(data.feature, 500),
      clip(data.contact, 120),
      clip(data.appVersion, 20),
      clip(data.android, 30),
      clip(data.device, 80)
    ]);
    return out({ ok: true });
  } catch (err) {
    return out({ ok: false, error: String(err) });
  }
}

function doGet() {
  return out({ ok: true, hint: 'ClassVibe feedback endpoint – use POST' });
}

function out(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj)).setMimeType(ContentService.MimeType.JSON);
}
