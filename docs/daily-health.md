# Daily health

Build a side-by-side debug APK on Windows with JDK 21 and Android SDK 36.1.

```powershell
.\gradlew.bat -PdailyPreview=true :app:assembleDebug
```

The preview uses `org.wit.vitasense.daily` and its own database. It uses the configured server if you sign in. Use guest mode with sample records. Normal builds retain the original application ID.

## Entry points

- Home → Health data for manual pulse, sleep and file imports.
- Mood → Journal for dates, notes, intensity and factors. Select an existing entry to edit it.
- Home → Calm space for paced breathing, optional sound, five senses and session history.
- Trends → Sleep for the wake-date log. Select a bar or a saved night to edit it.
- Trends → Experiments for 7, 14 or 28 days. Tap a past or current day to change a check-in. Comparisons use recorded days only. Positive mood is the mean daily fraction of positive entries. A difference between periods does not establish a cause.
- Profile → Privacy controls device authentication, screenshot protection, AI context and account note sharing.

## File import

Choose a UTF-8 file up to 4 MB. One CSV file can contain heart rates or sleep intervals. Use ISO timestamps with a UTC offset. The date is the local wake date. The CSV reader accepts simple columns without embedded commas.

```csv
timestamp,heartRate
2026-01-01T08:15:00+08:00,72
```

```csv
date,startAt,endAt
2026-01-02,2026-01-01T23:15:00+08:00,2026-01-02T07:15:00+08:00
```

A VitaSense JSON bundle can include both.

```json
{
  "batchId": "example",
  "sourceType": "export",
  "generatedAt": "2026-01-03T08:00:00Z",
  "heartRateSamples": [{"timestamp":"2026-01-01T08:15:00+08:00","heartRate":72}],
  "sleepRecords": [{"date":"2026-01-02","startAt":"2026-01-01T23:15:00+08:00","endAt":"2026-01-02T07:15:00+08:00"}]
}
```

The importer keeps one reading per timestamp and the longest valid sleep interval per wake date within a batch. Existing nights take priority. Manual edits use the original cloud ID. Input limits are 35–220 bpm and 1–15 hours per night. Health Connect on Android 14+ reads the last seven days on demand, retaining at most one pulse per minute. No background permission is requested.

## Storage and sharing

Room 7 adds five local tables. Journal details and sleep quality are keyed by the source record ID. Experiments, ratings, factors and practice logs remain local. Switching accounts through the account reset path or clearing health data clears these local additions. Health Connect source records and demo batches are omitted from account uploads. Derived summaries can be included in user-authorized AI, reports and family features. Changes to sharing settings do not recall previously shared copies.

HRV is estimated from pulse samples. Assessment requires sleep, overnight samples and personal baselines. Missing assessments remain gaps. Sample imports are blocked when personal readings exist. The first personal import replaces the sample readings.
