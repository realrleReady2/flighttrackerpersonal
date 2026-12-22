# Flighty-Lite Backend Poller

A small, free Python polling service for the personal Android Flight Tracker. It polls **AirLabs API v9** for the flights in [`flights.json`](flights.json), enriches each flight with free live aircraft data from **`adsb.lol`** by tail number (no API key required), keeps a baseline in [`state.json`](state.json), and sends high-priority Android push notifications through Firebase Cloud Messaging (FCM HTTP v1) when something meaningful changes.

No server is required: GitHub Actions runs the poller on a schedule and commits the updated `state.json` back to the repository.

## What it does

1. **Adaptive polling (cost guard)** based on `scheduled_out`:
   - **More than 24 hours out:** polls at most once every 12 hours.
   - **4 to 24 hours out:** polls at most once every 30 minutes.
   - **Less than 4 hours out, or airborne** (`actual_out` set without `actual_in`, or status includes En Route / Airborne): polls every run.
   - The last poll time is stored per flight as `last_polled_at` in `state.json`; skipped polls do not call AirLabs.
2. **AirLabs API v9 polling:** queries `GET https://airlabs.co/api/v9/flight?flight_iata={ident}&api_key={AIRLABS_API_KEY}` and maps the `response` object into our normalized fields:
   - `status` ← `status` (e.g. `scheduled`, `en-route`, `landed`, `cancelled`)
   - `gate_origin` ← `dep_gate`, `terminal_origin` ← `dep_terminal`
   - `scheduled_out` ← `dep_time_utc` or `dep_time`
   - `estimated_out` ← `dep_estimated_utc` / `dep_estimated` / `dep_actual_utc`
   - `estimated_in` ← `arr_estimated_utc` / `arr_estimated` / `arr_actual_utc`
   - `registration` ← `reg_number`, `origin` ← `dep_iata`, `destination` ← `arr_iata`
3. **`adsb.lol` live enrichment:** when a tail number (`registration`) is present, queries `GET https://api.adsb.lol/v2/reg/{registration}` (no API key, short timeout, graceful fallback on network/404 errors) and stores `adsb_live` metadata (`airborne`, `callsign`, `altitude_ft`, `ground_speed_kt`) from `ac[0]` (`alt_baro`, `gs`, `flight`, `lat`, `lon`).
4. **Diff engine:** compares `status`, `gate_origin`, `terminal_origin`, `estimated_out`, `estimated_in`, and `registration` against `state.json`.
5. **Timestamp flicker deduplication:** changes smaller than **5 minutes (< 300 seconds)** for `estimated_out` and `estimated_in` are ignored and the previous baseline is kept.
6. **Inbound aircraft / tail number tracking:** tracks the `registration` (tail number) and detects tail-number changes. When a flight is still `scheduled` but its tail number is airborne on another callsign in `adsb.lol`, the poller sets `inbound_airborne: true`, raises an `inbound_airborne` alert, and includes inbound aircraft details in other alerts. Legacy inbound-aircraft objects (`inbound_faa` / `inbound` / `inbound_flight` / flat `inbound_*` fields) are still supported if present.
7. **FCM notification:** sends a high-priority Android message with both `notification` and `data` fields whenever a meaningful change is detected. Every alert includes the full current snapshot (`ident`, `alert_type`, `title`, `body`, `status`, `gate_origin`, `terminal_origin`, `estimated_out`, `estimated_in`, `registration`, `timestamp`).
8. **State persistence:** writes the updated `state.json`; the GitHub workflow commits and pushes it only when it actually changed.

## Files

| File | Purpose |
| --- | --- |
| `flights.json` | List of tracked flights. Example entry: `{"ident": "AI101", "date": "2026-12-24", "active": true}`. Set `"active": false` to temporarily pause a flight. `date` is the travel date in UTC (`YYYY-MM-DD`) and is used to pick the right flight from AirLabs' response for that ident. |
| `state.json` | Persisted per-flight snapshot, baseline timestamps, `last_polled_at`, `scheduled_out`, `registration`, `origin`/`destination`, `inbound` info, and `adsb_live`/`inbound_airborne` live metadata. Starts as `{}`. |
| `poll_flights.py` | Poller implementation. |
| `tests/test_poll_flights.py` | Unit tests (no network required). |
| `requirements.txt` | `requests`, `google-auth`, `pytest`. |
| `../.github/workflows/poll.yml` | GitHub Actions schedule + manual dispatch workflow. |

### State schema

State is keyed by `"<IDENT>:<DATE>"` so the same flight number can be tracked on different days:

```json
{
  "AI101:2026-12-24": {
    "ident": "AI101",
    "date": "2026-12-24",
    "initialized": true,
    "status": "Scheduled",
    "gate_origin": "A1",
    "terminal_origin": "2",
    "estimated_out": "2026-12-24T10:00:00Z",
    "estimated_in": "2026-12-24T13:00:00Z",
    "registration": "VT-ABC",
    "origin": "DEL",
    "destination": "BOM",
    "scheduled_out": "2026-12-24T10:00:00Z",
    "actual_out": null,
    "actual_in": null,
    "inbound": null,
    "adsb_live": {
      "airborne": true,
      "callsign": "AIC100",
      "altitude_ft": 12000,
      "ground_speed_kt": 320
    },
    "inbound_airborne": true,
    "last_polled_at": "2026-12-22T12:00:00Z",
    "updated_at": "2026-12-22T12:00:00Z"
  }
}
```

The very first successful poll for a flight records the baseline without sending a notification. Later polls compare against that baseline.

## GitHub Secrets setup (exact steps)

You need three repository secrets. The workflow reads them as `AIRLABS_API_KEY`, `FCM_SERVICE_ACCOUNT_JSON`, and `FCM_DEVICE_TOKEN`. `adsb.lol` is free and needs **no** key or secret.

### 1. `AIRLABS_API_KEY`

1. Create/sign in to an AirLabs account at <https://airlabs.co/> and get a free API key from the dashboard (the adaptive polling above keeps request volume low).
2. In this GitHub repository, open **Settings → Secrets and variables → Actions → New repository secret**.
3. Name: `AIRLABS_API_KEY`. Value: paste the API key. Click **Add secret**.
4. Never commit the key or put it in `poll_flights.py`; the poller reads it from the `AIRLABS_API_KEY` environment variable (provided by the workflow secret).

### 2. `FCM_SERVICE_ACCOUNT_JSON`

1. Open the [Firebase console](https://console.firebase.google.com/) and select (or create) the Firebase project used by the Android app. The Android app's `google-services.json` must belong to this same project.
2. In **Project settings → Cloud Messaging**, make sure the **Firebase Cloud Messaging API (V1)** is enabled. If it is disabled, enable it in the Google Cloud console for the same project.
3. In **Project settings → Service accounts**, click **Generate new private key** and confirm. A JSON file is downloaded. Keep it private; never commit it.
4. In GitHub, create a new repository secret named `FCM_SERVICE_ACCOUNT_JSON` and paste the **entire contents** of the downloaded JSON file (including the private key). It is parsed with `json.loads`, so the raw multi-line JSON is fine. Click **Add secret**.

The poller uses the JSON's `project_id` to call:

```text
POST https://fcm.googleapis.com/v1/projects/{project_id}/messages:send
```

### 3. `FCM_DEVICE_TOKEN`

1. Install and open the Flighty-Lite Android app on the device (after it has been built with your `google-services.json` in `android-app/app/google-services.json`).
2. The app registers with Firebase Cloud Messaging and stores/logs the FCM registration token (see `FlightMessagingService.onNewToken` / the app's settings screen; the token is a long string like `dGhpcy1pcy1hLXRva2Vu...`).
3. Copy the device token from the app/log output.
4. In GitHub, create a new repository secret named `FCM_DEVICE_TOKEN` and paste the token. Click **Add secret**.

> If the app is reinstalled or the FCM token rotates, update `FCM_DEVICE_TOKEN` with the new token.

### 4. Enable workflow write access

The workflow commits `backend-poller/state.json` back to the repository:

1. Open **Settings → Actions → General**.
2. Under **Workflow permissions**, select **Read and write permissions** and save.
   (The workflow also declares `permissions: contents: write` in `.github/workflows/poll.yml`.)
3. If the `master`/`main` branch is protected, allow the GitHub Actions bot to push, or adjust the protection rules.

### 5. Configure tracked flights

Edit [`flights.json`](flights.json) and add the flights you care about:

```json
[
  {"ident": "AI101", "date": "2026-12-24", "active": true},
  {"ident": "UA142", "date": "2026-12-26", "active": true}
]
```

- `ident`: airline flight identifier (for example `AI101` or `UAL123`).
- `date`: departure date in UTC, `YYYY-MM-DD`. Must match the date in AirLabs' normalized `scheduled_out` (UTC).
- `active`: `false` skips polling without deleting state.

Commit and push the change; the next workflow run (or a manual dispatch) picks it up.

## Scheduling: public vs private repositories

`.github/workflows/poll.yml` has two triggers:

```yaml
on:
  schedule:
    - cron: "*/10 * * * *"
  workflow_dispatch:
```

- **Public repository (recommended for GitHub Free):** GitHub's built-in cron is reliable on public repos. It runs roughly every 10 minutes (GitHub may delay scheduled jobs during busy periods). Note that GitHub disables scheduled workflows after 60 days of repository inactivity, so occasional activity (or manual dispatch) keeps it enabled.
- **Private repository on GitHub Free:** scheduled workflows can be unreliable or delayed. Keep the `workflow_dispatch` trigger and have an external cron service call the GitHub API every 10 minutes.

### Using an external cron service (e.g. cron-job.org) with `workflow_dispatch`

1. Create a fine-grained GitHub personal access token (PAT) limited to this repository with **Actions: Read and write** and **Contents: Read and write** permission. (A classic token with `repo` also works.)
2. On cron-job.org (or any scheduler), create a job every 10 minutes that sends:

   ```text
   POST https://api.github.com/repos/<OWNER>/<REPO>/actions/workflows/poll.yml/dispatches
   ```

   Headers:

   ```text
   Authorization: Bearer <YOUR_GITHUB_PAT>
   Accept: application/vnd.github+json
   X-GitHub-Api-Version: 2022-11-28
   Content-Type: application/json
   ```

   Body:

   ```json
   {"ref": "master"}
   ```

   Replace `master` with your default branch name if different.

3. You can also trigger a run manually from the repository's **Actions → Poll Tracked Flights → Run workflow** button.

The workflow has a `concurrency` group so overlapping runs do not race each other.

## Notification behavior

Each detected event produces one FCM message with:

- `notification.title` / `notification.body` for background display.
- `data` fields required by the Android `FlightMessagingService`:
  - `ident`, `alert_type`, `title`, `body`
  - `status`, `gate_origin`, `terminal_origin`
  - `estimated_out`, `estimated_in`, `registration`
  - `timestamp` (ISO-8601 UTC)
- `android.priority: "high"` and `android.notification.channel_id: "flight_alerts"` (matching the Android app's notification channel) plus `sound: "default"`.

Example `alert_type` values: `status_change`, `gate_change`, `terminal_change`, `estimate_change`, `aircraft_change`, `inbound_airborne`, `inbound_aircraft_change`, `inbound_delay`.

## Local development and tests

```bash
cd backend-poller
python -m pip install -r requirements.txt
python -m pytest -q
```

To run the poller locally with real credentials, set the environment variables and run from the repository root:

```bash
# PowerShell
$env:AIRLABS_API_KEY = "..."
$env:FCM_SERVICE_ACCOUNT_JSON = Get-Content -Raw path\to\service-account.json
$env:FCM_DEVICE_TOKEN = "..."
python backend-poller/poll_flights.py
```

```bash
# bash
export AIRLABS_API_KEY="..."
export FCM_SERVICE_ACCOUNT_JSON="$(cat path/to/service-account.json)"
export FCM_DEVICE_TOKEN="..."
python backend-poller/poll_flights.py
```

The tests mock AirLabs, `adsb.lol`, FCM token fetching, and HTTP posts, so no real network access or credentials are needed to run `pytest`.

## Troubleshooting

- **`AIRLABS_API_KEY is not set`** — add the repository secret (or export it locally).
- **`Invalid FCM_SERVICE_ACCOUNT_JSON`** — paste the complete service-account JSON file into the secret; it must include `project_id`.
- **No alerts on first run** — expected: the first poll establishes the baseline silently.
- **401/403 from FCM** — verify the FCM HTTP v1 API is enabled for the Firebase project and the service account belongs to that project.
- **No flight found for ident/date** — AirLabs `flight_iata` lookups may return a different day's flight or nothing; make sure `date` matches the flight's normalized `scheduled_out` date in UTC.
- **`adsb.lol` warnings / no `adsb_live` data** — expected occasionally (unknown tail, 404, rate limit, or network timeout). Enrichment is best-effort and never fails a poll.
- **`state.json` changes are not committed** — confirm **Settings → Actions → General → Workflow permissions** is set to **Read and write**, and that the branch is not protected against the Actions bot.

Never commit API keys, service-account JSON, or device tokens to the repository — only GitHub Secrets.
