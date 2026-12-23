#!/usr/bin/env python3
"""Flighty-Lite backend poller.

Polls AirLabs API v9 for the flights listed in ``flights.json``, enriches them
with free ``adsb.lol`` live aircraft data by tail number, applies an adaptive
polling cost guard, diffs the result against ``state.json`` (including
tail-number / inbound aircraft tracking), and pushes meaningful changes to the
Android app through Firebase Cloud Messaging HTTP v1.

The module is written so that every side effect (clock, HTTP, FCM) can be
injected, which keeps the unit tests fast and network-free.
"""

from __future__ import annotations

import json
import logging
import os
import sys
from dataclasses import dataclass, replace
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, Iterable, List, Optional, Set, Tuple
from urllib.parse import quote

import requests

LOGGER = logging.getLogger("flight-poller")

AIRLABS_BASE_URL = "https://airlabs.co/api/v9"
AIRLABS_TIMEOUT_SECONDS = 20
AVIATIONSTACK_BASE_URL = "http://api.aviationstack.com/v1/flights"
AVIATIONSTACK_TIMEOUT_SECONDS = 8
ADSB_LOL_BASE_URL = "https://api.adsb.lol/v2/reg"
ADSB_LOL_TIMEOUT_SECONDS = 8
AIRPLANES_LIVE_BASE_URL = "https://api.airplanes.live/v2/reg"
AIRPLANES_LIVE_TIMEOUT_SECONDS = 8

FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
FCM_ENDPOINT = "https://fcm.googleapis.com/v1/projects/{project_id}/messages:send"
FCM_TIMEOUT_SECONDS = 15
FCM_ANDROID_CHANNEL_ID = "flight_alerts"

DAY_SECONDS = 24 * 60 * 60
SHORT_HORIZON_SECONDS = 4 * 60 * 60
LONG_HORIZON_POLL_INTERVAL_SECONDS = 12 * 60 * 60
MEDIUM_HORIZON_POLL_INTERVAL_SECONDS = 30 * 60

FLICKER_TOLERANCE_SECONDS = 300
INBOUND_DELAY_ALERT_THRESHOLD_MINUTES = 5

TRACKED_FIELDS = (
    "status",
    "gate_origin",
    "terminal_origin",
    "estimated_out",
    "estimated_in",
    "registration",
)
FLICKER_FIELDS = frozenset({"estimated_out", "estimated_in"})
AIRBORNE_STATUS_MARKERS = (
    "en route",
    "en-route",
    "enroute",
    "airborne",
    "in air",
    "in flight",
    "departed",
)


@dataclass(frozen=True)
class Change:
    """A single meaningful field difference between two polls."""

    field: str
    old: Optional[str]
    new: Optional[str]


@dataclass(frozen=True)
class Alert:
    """A user-facing notification event derived from one or more changes."""

    ident: str
    alert_type: str
    title: str
    body: str
    timestamp: str


# ---------------------------------------------------------------------------
# Time and value helpers
# ---------------------------------------------------------------------------


def utc_now() -> datetime:
    return datetime.now(timezone.utc)


def parse_iso_utc(value: Any) -> Optional[datetime]:
    """Parse an ISO-8601 timestamp into an aware UTC datetime, or return None."""
    if not isinstance(value, str):
        return None
    raw = value.strip()
    if not raw:
        return None
    if raw.endswith(("Z", "z")):
        raw = raw[:-1] + "+00:00"
    try:
        parsed = datetime.fromisoformat(raw)
    except ValueError:
        return None
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)


def format_iso_utc(value: datetime) -> str:
    return value.astimezone(timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")


def normalize_timestamp(value: Any) -> Optional[str]:
    """Normalize AirLabs timestamps (ISO-ish strings or unix epoch) to ISO UTC."""
    if isinstance(value, bool) or value is None:
        return None
    if isinstance(value, (int, float)):
        seconds = float(value)
        if abs(seconds) > 1e11:
            seconds /= 1000.0
        try:
            return format_iso_utc(datetime.fromtimestamp(seconds, tz=timezone.utc))
        except (OverflowError, OSError, ValueError):
            return None
    if isinstance(value, str):
        text = value.strip()
        if not text:
            return None
        parsed = parse_iso_utc(text)
        if parsed is not None:
            return format_iso_utc(parsed)
        return text
    return normalize_text(value)


def normalize_text(value: Any) -> Optional[str]:
    """Normalize API/state values so None and blank strings compare equal."""
    if value is None:
        return None
    if isinstance(value, str):
        text = value.strip()
        return text or None
    text = str(value).strip()
    return text or None


def flight_key(ident: Any, date: Any = None) -> str:
    """Build the key used for a flight's record inside ``state.json``."""
    ident_text = normalize_text(ident) or ""
    date_text = normalize_text(date)
    return f"{ident_text}:{date_text}" if date_text else ident_text


def _first_text(mapping: Dict[str, Any], keys: Iterable[str]) -> Optional[str]:
    for key in keys:
        value = normalize_text(mapping.get(key))
        if value:
            return value
    return None


def _first_value(mapping: Dict[str, Any], keys: Iterable[str]) -> Any:
    for key in keys:
        value = mapping.get(key)
        if value is None:
            continue
        if isinstance(value, str) and not value.strip():
            continue
        return value
    return None


def _to_number(value: Any) -> Optional[float]:
    if isinstance(value, bool) or value is None:
        return None
    if isinstance(value, (int, float)):
        return float(value)
    if isinstance(value, str):
        text = value.strip().lower()
        if not text or text == "ground":
            return None
        try:
            return float(text)
        except ValueError:
            return None
    return None


def _number_or_int(value: Any) -> Optional[float]:
    number = _to_number(value)
    if number is None:
        return None
    if number.is_integer():
        return int(number)
    return number


def _display(value: Optional[str]) -> str:
    return value if value else "unknown"


# ---------------------------------------------------------------------------
# Adaptive polling cost guard
# ---------------------------------------------------------------------------


def is_airborne(flight_state: Optional[Dict[str, Any]]) -> bool:
    """Return True when the aircraft has departed but not yet arrived."""
    if not isinstance(flight_state, dict):
        return False
    actual_out = normalize_text(flight_state.get("actual_out"))
    actual_in = normalize_text(flight_state.get("actual_in"))
    if actual_out and not actual_in:
        return True
    status = (normalize_text(flight_state.get("status")) or "").lower()
    return any(marker in status for marker in AIRBORNE_STATUS_MARKERS)


def polling_interval_seconds(flight_state: Optional[Dict[str, Any]], now: datetime) -> int:
    """Return the minimum seconds between polls (0 means poll every run).

    Tiers are based on ``scheduled_out`` in the stored flight state:

    * more than 24h out: at most once every 12 hours
    * 4h to 24h out: at most once every 30 minutes
    * less than 4h out, or airborne: every run
    * unknown schedule: every run (so the first poll is never skipped)
    """
    state = flight_state if isinstance(flight_state, dict) else {}
    if is_airborne(state):
        return 0

    scheduled_dt = parse_iso_utc(state.get("scheduled_out"))
    if scheduled_dt is None:
        return 0

    remaining = (scheduled_dt - now).total_seconds()
    if remaining > DAY_SECONDS:
        return LONG_HORIZON_POLL_INTERVAL_SECONDS
    if remaining >= SHORT_HORIZON_SECONDS:
        return MEDIUM_HORIZON_POLL_INTERVAL_SECONDS
    return 0


def should_poll(flight_state: Optional[Dict[str, Any]], now: datetime) -> bool:
    """Decide whether a flight is due for a poll at ``now``."""
    interval = polling_interval_seconds(flight_state, now)
    if interval <= 0:
        return True

    state = flight_state if isinstance(flight_state, dict) else {}
    last_polled = parse_iso_utc(state.get("last_polled_at"))
    if last_polled is None:
        return True
    return (now - last_polled).total_seconds() >= interval


# ---------------------------------------------------------------------------
# AirLabs parsing and adsb.lol enrichment
# ---------------------------------------------------------------------------

AIRLABS_FIELD_MAP = (
    ("ident", ("flight_iata", "ident", "flight_icao", "flight_number"), False),
    ("status", ("status",), False),
    ("gate_origin", ("dep_gate",), False),
    ("terminal_origin", ("dep_terminal",), False),
    ("gate_destination", ("arr_gate",), False),
    ("terminal_destination", ("arr_terminal",), False),
    ("scheduled_out", ("dep_time_utc", "dep_time"), True),
    ("scheduled_in", ("arr_time_utc", "arr_time"), True),
    (
        "estimated_out",
        ("dep_estimated_utc", "dep_estimated", "dep_actual_utc"),
        True,
    ),
    (
        "estimated_in",
        ("arr_estimated_utc", "arr_estimated", "arr_actual_utc"),
        True,
    ),
    ("actual_out", ("dep_actual_utc", "dep_actual"), True),
    ("actual_in", ("arr_actual_utc", "arr_actual"), True),
    ("registration", ("reg_number",), False),
    ("aircraft_icao", ("aircraft_icao",), False),
    ("delayed", ("delayed",), False),
    ("origin", ("dep_iata",), False),
    ("destination", ("arr_iata",), False),
)


def normalize_airlabs_flight(raw: Any) -> Optional[Dict[str, Any]]:
    """Map an AirLabs flight object onto our normalized tracked fields."""
    if not isinstance(raw, dict):
        return None
    normalized: Dict[str, Any] = {}
    for field, keys, is_timestamp in AIRLABS_FIELD_MAP:
        if is_timestamp:
            value = normalize_timestamp(_first_value(raw, keys))
        else:
            value = _first_text(raw, keys)
        if value is not None:
            normalized[field] = value
    return normalized or None


def _parse_airlabs_payload(payload: Any) -> List[Any]:
    if isinstance(payload, list):
        return payload
    if isinstance(payload, dict):
        error = payload.get("error")
        if error:
            if isinstance(error, dict):
                message = error.get("message") or error.get("code") or error
            else:
                message = error
            raise RuntimeError(f"AirLabs API error: {message}")
        data = payload.get("response")
        if isinstance(data, list):
            return data
        if isinstance(data, dict):
            return [data]
        if any(key in payload for key in ("flight_iata", "dep_iata", "reg_number")):
            return [payload]
    return []


def _airlabs_get(
    http: Any, url: str, timeout: int, *, allow_not_found: bool = False
) -> Any:
    response = http.get(
        url,
        headers={"Accept": "application/json"},
        timeout=timeout,
    )
    if allow_not_found and getattr(response, "status_code", 200) == 404:
        return None
    response.raise_for_status()
    return response.json()


def _select_schedule_entry(entries: Iterable[Any], date: Any = None) -> Optional[Dict[str, Any]]:
    valid = [entry for entry in entries if isinstance(entry, dict)]
    if not valid:
        return None
    date_text = normalize_text(date)
    if not date_text:
        return valid[0]
    for entry in valid:
        dep_raw = _first_value(entry, ("dep_time_utc", "dep_time"))
        dep_dt = parse_iso_utc(normalize_timestamp(dep_raw))
        if dep_dt is not None and dep_dt.date().isoformat() == date_text:
            return entry
    return valid[0]


def fetch_flights(
    ident: str,
    api_key: str,
    *,
    session: Any = None,
    timeout: int = AIRLABS_TIMEOUT_SECONDS,
    date: Any = None,
) -> List[Dict[str, Any]]:
    """GET /flight (or fall back to /schedules) from AirLabs and normalize."""
    http = session or requests
    query = (
        f"flight_iata={quote(ident, safe='')}"
        f"&api_key={quote(api_key, safe='')}"
    )
    flight_url = f"{AIRLABS_BASE_URL}/flight?{query}"
    payload = _airlabs_get(http, flight_url, timeout, allow_not_found=True)
    raw_flights = _parse_airlabs_payload(payload) if payload is not None else []

    flights: List[Dict[str, Any]] = []
    for item in raw_flights:
        normalized = normalize_airlabs_flight(item)
        if normalized:
            flights.append(normalized)

    if not flights:
        schedules_url = f"{AIRLABS_BASE_URL}/schedules?{query}"
        schedule_payload = _airlabs_get(http, schedules_url, timeout)
        schedule_entry = _select_schedule_entry(
            _parse_airlabs_payload(schedule_payload), date
        )
        if schedule_entry is not None:
            normalized = normalize_airlabs_flight(schedule_entry)
            if normalized:
                return [normalized]
        # Fall back to /routes for future flights (>48h out)
        routes_url = f"{AIRLABS_BASE_URL}/routes?{query}"
        route_payload = _airlabs_get(http, routes_url, timeout, allow_not_found=True)
        route_entries = _parse_airlabs_payload(route_payload) if route_payload is not None else []
        if route_entries:
            r = route_entries[0]
            date_prefix = normalize_text(date) or ""
            dep_t = normalize_text(r.get("dep_time")) or normalize_text(r.get("dep_time_utc"))
            arr_t = normalize_text(r.get("arr_time")) or normalize_text(r.get("arr_time_utc"))
            sched_out = f"{date_prefix} {dep_t}" if (date_prefix and dep_t) else dep_t
            sched_in = f"{date_prefix} {arr_t}" if (date_prefix and arr_t) else arr_t
            dep_terms = r.get("dep_terminals")
            arr_terms = r.get("arr_terminals")
            return [{
                "ident": normalize_text(r.get("flight_iata")) or ident,
                "status": "scheduled",
                "origin": normalize_text(r.get("dep_iata")),
                "destination": normalize_text(r.get("arr_iata")),
                "terminal_origin": str(dep_terms[0]) if isinstance(dep_terms, list) and dep_terms else None,
                "terminal_destination": str(arr_terms[0]) if isinstance(arr_terms, list) and arr_terms else None,
                "scheduled_out": sched_out,
                "estimated_out": sched_out,
                "scheduled_in": sched_in,
                "estimated_in": sched_in,
                "duration": r.get("duration"),
            }]
        return []

    if normalize_text(date):
        selected = select_flight(flights, date)
        if selected:
            return [selected]
        # Date didn't match today's live flight — fall back to /routes for future dates
        routes_url = f"{AIRLABS_BASE_URL}/routes?{query}"
        route_payload = _airlabs_get(http, routes_url, timeout, allow_not_found=True)
        route_entries = _parse_airlabs_payload(route_payload) if route_payload is not None else []
        if route_entries:
            r = route_entries[0]
            date_prefix = normalize_text(date) or ""
            dep_t = normalize_text(r.get("dep_time")) or normalize_text(r.get("dep_time_utc"))
            arr_t = normalize_text(r.get("arr_time")) or normalize_text(r.get("arr_time_utc"))
            sched_out = f"{date_prefix} {dep_t}" if (date_prefix and dep_t) else dep_t
            sched_in = f"{date_prefix} {arr_t}" if (date_prefix and arr_t) else arr_t
            dep_terms = r.get("dep_terminals")
            arr_terms = r.get("arr_terminals")
            return [{
                "ident": normalize_text(r.get("flight_iata")) or ident,
                "status": "scheduled",
                "origin": normalize_text(r.get("dep_iata")),
                "destination": normalize_text(r.get("arr_iata")),
                "terminal_origin": str(dep_terms[0]) if isinstance(dep_terms, list) and dep_terms else None,
                "terminal_destination": str(arr_terms[0]) if isinstance(arr_terms, list) and arr_terms else None,
                "scheduled_out": sched_out,
                "estimated_out": sched_out,
                "scheduled_in": sched_in,
                "estimated_in": sched_in,
                "duration": r.get("duration"),
            }]
        return []
    return flights


AVIATIONSTACK_MISSING_TRIGGER_FIELDS = (
    "gate_origin",
    "terminal_origin",
    "registration",
    "estimated_out",
)
AVIATIONSTACK_FILL_FIELDS = (
    "origin",
    "destination",
    "gate_origin",
    "terminal_origin",
    "gate_destination",
    "terminal_destination",
    "scheduled_out",
    "estimated_out",
    "scheduled_in",
    "estimated_in",
    "registration",
    "status",
)


def normalize_aviationstack_flight(raw: Any) -> Optional[Dict[str, Any]]:
    """Map an Aviationstack ``data`` entry onto our normalized flight fields."""
    if not isinstance(raw, dict):
        return None
    departure = raw.get("departure") if isinstance(raw.get("departure"), dict) else {}
    arrival = raw.get("arrival") if isinstance(raw.get("arrival"), dict) else {}
    aircraft = raw.get("aircraft") if isinstance(raw.get("aircraft"), dict) else {}
    flight_info = raw.get("flight") if isinstance(raw.get("flight"), dict) else {}

    normalized: Dict[str, Any] = {}
    ident = _first_text(flight_info, ("iata", "number"))
    if ident:
        normalized["ident"] = ident
    status = _first_text(raw, ("flight_status", "status"))
    if status:
        normalized["status"] = status
    origin = _first_text(departure, ("iata",))
    if origin:
        normalized["origin"] = origin
    destination = _first_text(arrival, ("iata",))
    if destination:
        normalized["destination"] = destination
    for field, source, keys in (
        ("gate_origin", departure, ("gate",)),
        ("terminal_origin", departure, ("terminal",)),
        ("gate_destination", arrival, ("gate",)),
        ("terminal_destination", arrival, ("terminal",)),
    ):
        value = _first_text(source, keys)
        if value:
            normalized[field] = value
    for field, source, keys in (
        ("scheduled_out", departure, ("scheduled",)),
        ("estimated_out", departure, ("estimated",)),
        ("scheduled_in", arrival, ("scheduled",)),
        ("estimated_in", arrival, ("estimated",)),
    ):
        value = normalize_timestamp(_first_value(source, keys))
        if value:
            normalized[field] = value
    registration = _first_text(aircraft, ("registration",)) or _first_text(
        raw, ("reg_number", "registration")
    )
    if registration:
        normalized["registration"] = registration
    return normalized or None


def _aviationstack_entry_date(raw: Any) -> Optional[str]:
    if not isinstance(raw, dict):
        return None
    raw_date = normalize_text(raw.get("flight_date"))
    if raw_date:
        parsed = parse_iso_utc(raw_date)
        if parsed is not None:
            return parsed.date().isoformat()
        try:
            return datetime.strptime(raw_date, "%Y-%m-%d").date().isoformat()
        except ValueError:
            pass
    departure = raw.get("departure") if isinstance(raw.get("departure"), dict) else {}
    scheduled = normalize_timestamp(_first_value(departure, ("scheduled",)))
    parsed = parse_iso_utc(scheduled)
    if parsed is not None:
        return parsed.date().isoformat()
    return None


def _select_aviationstack_entry(entries: Iterable[Any], date: Any = None) -> Optional[Dict[str, Any]]:
    valid = [entry for entry in entries if isinstance(entry, dict)]
    if not valid:
        return None
    date_text = normalize_text(date)
    if not date_text:
        return valid[0]
    try:
        target_day = datetime.strptime(date_text[:10], "%Y-%m-%d").date()
    except ValueError:
        return valid[0]
    best: Optional[Dict[str, Any]] = None
    best_diff: Optional[int] = None
    for entry in valid:
        entry_date = _aviationstack_entry_date(entry)
        if not entry_date:
            continue
        try:
            entry_day = datetime.strptime(entry_date, "%Y-%m-%d").date()
        except ValueError:
            continue
        diff = abs((entry_day - target_day).days)
        if diff > 1:
            continue
        if best is None or best_diff is None or diff < best_diff:
            best = entry
            best_diff = diff
    return best if best is not None else valid[0]


def fetch_aviationstack_flight(
    ident: str,
    api_key: str,
    *,
    session: Any = None,
    timeout: int = AVIATIONSTACK_TIMEOUT_SECONDS,
    date: Any = None,
) -> Optional[Dict[str, Any]]:
    """Look up a flight on Aviationstack; return None gracefully on any failure."""
    key = normalize_text(api_key)
    ident_text = normalize_text(ident)
    if not key or not ident_text:
        return None
    http = session or requests
    url = (
        f"{AVIATIONSTACK_BASE_URL}?access_key={quote(key, safe='')}"
        f"&flight_iata={quote(ident_text, safe='')}"
    )
    try:
        response = http.get(
            url,
            headers={"Accept": "application/json"},
            timeout=timeout,
        )
        if getattr(response, "status_code", 200) >= 400:
            LOGGER.info(
                "Aviationstack returned HTTP %s for %s", response.status_code, ident_text
            )
            return None
        response.raise_for_status()
        payload = response.json()
    except Exception as exc:  # noqa: BLE001 - fallback must never fail a poll
        LOGGER.warning("Aviationstack lookup failed for %s: %s", ident_text, exc)
        return None

    if not isinstance(payload, dict):
        return None
    if payload.get("error"):
        LOGGER.warning("Aviationstack error for %s: %s", ident_text, payload.get("error"))
        return None
    data = payload.get("data")
    if not isinstance(data, list) or not data:
        return None
    entry = _select_aviationstack_entry(data, date)
    if entry is None:
        return None
    return normalize_aviationstack_flight(entry)


def needs_aviationstack_enrichment(flight: Optional[Dict[str, Any]]) -> bool:
    """True when AirLabs returned nothing or is missing fields we track."""
    if not isinstance(flight, dict):
        return True
    return any(
        normalize_text(flight.get(field)) is None
        for field in AVIATIONSTACK_MISSING_TRIGGER_FIELDS
    )


def aviationstack_agrees(flight: Dict[str, Any], av_flight: Dict[str, Any]) -> bool:
    """Return True when both sources agree on every comparable route/status field."""
    compared = 0
    for field in ("origin", "destination", "status"):
        left = normalize_text(flight.get(field))
        right = normalize_text(av_flight.get(field))
        if left and right:
            compared += 1
            if left.casefold() != right.casefold():
                return False
    return compared > 0


def merge_flight_fields(
    flight: Dict[str, Any], fallback: Dict[str, Any]
) -> Dict[str, Any]:
    """Fill missing fields from ``fallback`` without overwriting valid values."""
    merged = dict(flight)
    for field in AVIATIONSTACK_FILL_FIELDS:
        if normalize_text(merged.get(field)) is not None:
            continue
        value = normalize_text(fallback.get(field))
        if value is not None:
            merged[field] = value
    return merged


def parse_adsb_aircraft(
    entry: Any, registration: Optional[str] = None
) -> Optional[Dict[str, Any]]:
    """Parse one ``ac`` entry from an adsb.lol response."""
    if not isinstance(entry, dict):
        return None
    alt_baro = entry.get("alt_baro")
    altitude_ft = _number_or_int(alt_baro)
    ground_speed_kt = _number_or_int(entry.get("gs"))
    callsign = normalize_text(entry.get("flight"))
    if callsign:
        callsign = callsign.upper()
    lat = _number_or_int(entry.get("lat"))
    lon = _number_or_int(entry.get("lon"))

    airborne = altitude_ft is not None
    is_ground = isinstance(alt_baro, str) and alt_baro.strip().lower() == "ground"
    if not airborne and not is_ground and lat is not None and lon is not None:
        if ground_speed_kt is not None and ground_speed_kt > 50:
            airborne = True

    if (
        not airborne
        and altitude_ft is None
        and ground_speed_kt is None
        and callsign is None
        and lat is None
        and lon is None
    ):
        return None

    return {
        "registration": normalize_text(registration),
        "airborne": airborne,
        "callsign": callsign,
        "altitude_ft": altitude_ft,
        "ground_speed_kt": ground_speed_kt,
        "lat": lat,
        "lon": lon,
    }


def fetch_adsb_aircraft(
    registration: Any,
    *,
    session: Any = None,
    timeout: int = ADSB_LOL_TIMEOUT_SECONDS,
) -> Optional[Dict[str, Any]]:
    """Look up a tail number on adsb.lol; return None gracefully on any failure."""
    reg = normalize_text(registration)
    if not reg:
        return None
    http = session or requests
    url = f"{ADSB_LOL_BASE_URL}/{quote(reg, safe='')}"
    try:
        response = http.get(
            url,
            headers={"Accept": "application/json"},
            timeout=timeout,
        )
        if getattr(response, "status_code", 200) >= 400:
            LOGGER.info("adsb.lol returned HTTP %s for %s", response.status_code, reg)
            return None
        response.raise_for_status()
        payload = response.json()
    except Exception as exc:  # noqa: BLE001 - live enrichment must never fail a poll
        LOGGER.warning("adsb.lol lookup failed for %s: %s", reg, exc)
        return None

    if not isinstance(payload, dict):
        return None
    aircraft = payload.get("ac")
    if not isinstance(aircraft, list) or not aircraft:
        return None
    for entry in aircraft:
        parsed = parse_adsb_aircraft(entry, registration=reg)
        if parsed is not None:
            return parsed
    return None


def fetch_airplanes_live_aircraft(
    registration: Any,
    *,
    session: Any = None,
    timeout: int = AIRPLANES_LIVE_TIMEOUT_SECONDS,
) -> Optional[Dict[str, Any]]:
    """Look up a tail number on airplanes.live; return None gracefully on failure."""
    reg = normalize_text(registration)
    if not reg:
        return None
    http = session or requests
    url = f"{AIRPLANES_LIVE_BASE_URL}/{quote(reg, safe='')}"
    try:
        response = http.get(
            url,
            headers={"Accept": "application/json"},
            timeout=timeout,
        )
        if getattr(response, "status_code", 200) >= 400:
            LOGGER.info(
                "airplanes.live returned HTTP %s for %s", response.status_code, reg
            )
            return None
        response.raise_for_status()
        payload = response.json()
    except Exception as exc:  # noqa: BLE001 - live enrichment must never fail a poll
        LOGGER.warning("airplanes.live lookup failed for %s: %s", reg, exc)
        return None

    if not isinstance(payload, dict):
        return None
    aircraft = payload.get("ac")
    if not isinstance(aircraft, list) or not aircraft:
        return None
    for entry in aircraft:
        parsed = parse_adsb_aircraft(entry, registration=reg)
        if parsed is not None:
            return parsed
    return None


def fetch_adsb_live(
    registration: Any,
    *,
    session: Any = None,
    adsb_timeout: int = ADSB_LOL_TIMEOUT_SECONDS,
    airplanes_timeout: int = AIRPLANES_LIVE_TIMEOUT_SECONDS,
) -> Optional[Dict[str, Any]]:
    """Fetch ADS-B live data from adsb.lol with airplanes.live fallback/cross-check."""
    reg = normalize_text(registration)
    if not reg:
        return None
    adsb_lol = fetch_adsb_aircraft(reg, session=session, timeout=adsb_timeout)
    airplanes_live = fetch_airplanes_live_aircraft(
        reg, session=session, timeout=airplanes_timeout
    )
    if adsb_lol is None and airplanes_live is None:
        return None
    if adsb_lol is None:
        return airplanes_live
    if airplanes_live is None:
        return adsb_lol

    merged = dict(adsb_lol)
    for field in (
        "airborne",
        "callsign",
        "altitude_ft",
        "ground_speed_kt",
        "lat",
        "lon",
    ):
        if merged.get(field) is None and airplanes_live.get(field) is not None:
            merged[field] = airplanes_live[field]
    merged["cross_checked"] = True
    merged["sources"] = ["adsb.lol", "airplanes.live"]
    return merged


def normalize_adsb_live(raw: Any) -> Optional[Dict[str, Any]]:
    """Return the persisted ``adsb_live`` metadata subset."""
    if not isinstance(raw, dict):
        return None
    airborne = bool(raw.get("airborne"))
    callsign = normalize_text(raw.get("callsign"))
    if callsign:
        callsign = callsign.upper()
    altitude_ft = _number_or_int(raw.get("altitude_ft"))
    ground_speed_kt = _number_or_int(raw.get("ground_speed_kt"))
    if (
        not airborne
        and callsign is None
        and altitude_ft is None
        and ground_speed_kt is None
    ):
        return None
    normalized: Dict[str, Any] = {
        "airborne": airborne,
        "callsign": callsign,
        "altitude_ft": altitude_ft,
        "ground_speed_kt": ground_speed_kt,
    }
    raw_sources = raw.get("sources")
    if isinstance(raw_sources, list):
        sources = [
            text
            for text in (normalize_text(item) for item in raw_sources)
            if text is not None
        ]
        if sources:
            normalized["sources"] = sources
    if raw.get("cross_checked") is True:
        normalized["cross_checked"] = True
    return normalized


def callsign_matches_ident(callsign: Any, ident: Any) -> bool:
    callsign_text = "".join((normalize_text(callsign) or "").upper().split())
    ident_text = "".join((normalize_text(ident) or "").upper().split())
    return bool(callsign_text and ident_text and callsign_text == ident_text)


def detect_inbound_airborne(
    ident: Any, status: Any, adsb_live: Optional[Dict[str, Any]]
) -> bool:
    """Flag a scheduled flight whose tail is airborne on a different callsign."""
    if not isinstance(adsb_live, dict) or not adsb_live.get("airborne"):
        return False
    if (normalize_text(status) or "").lower() != "scheduled":
        return False
    callsign = normalize_text(adsb_live.get("callsign"))
    if not callsign:
        return False
    return not callsign_matches_ident(callsign, ident)


def flight_date(flight: Dict[str, Any]) -> Optional[str]:
    if not isinstance(flight, dict):
        return None
    for key in (
        "scheduled_out",
        "estimated_out",
        "actual_out",
        "scheduled_off",
        "scheduled_in",
        "estimated_in",
        "actual_in",
    ):
        parsed = parse_iso_utc(flight.get(key))
        if parsed is not None:
            return parsed.date().isoformat()
    return None


def select_flight(
    flights: Iterable[Dict[str, Any]], date: Any = None
) -> Optional[Dict[str, Any]]:
    """Pick the flight object for the configured travel date (UTC)."""
    valid = [flight for flight in (flights or []) if isinstance(flight, dict)]
    if not valid:
        return None
    date_text = normalize_text(date)
    if not date_text:
        return valid[0]
    for flight in valid:
        if flight_date(flight) == date_text:
            return flight
    # Handle local-vs-UTC timezone rollover (e.g., 05:00 IST on Dec 23 is 23:30 UTC on Dec 22)
    try:
        target_day = datetime.strptime(date_text, "%Y-%m-%d").date()
    except ValueError:
        target_day = None
    if target_day is not None:
        for flight in valid:
            f_date_str = flight_date(flight)
            if f_date_str:
                try:
                    f_day = datetime.strptime(f_date_str, "%Y-%m-%d").date()
                    if abs((f_day - target_day).days) <= 1:
                        return flight
                except ValueError:
                    pass
    return None


def extract_snapshot(flight: Dict[str, Any]) -> Dict[str, Optional[str]]:
    flight = flight if isinstance(flight, dict) else {}
    return {field: normalize_text(flight.get(field)) for field in TRACKED_FIELDS}


def compute_delay_minutes(scheduled: Any, estimated: Any) -> Optional[int]:
    scheduled_dt = parse_iso_utc(scheduled)
    estimated_dt = parse_iso_utc(estimated)
    if scheduled_dt is None or estimated_dt is None:
        return None
    return int(round((estimated_dt - scheduled_dt).total_seconds() / 60.0))


def normalize_inbound(raw: Any) -> Optional[Dict[str, Any]]:
    """Normalize an inbound-aircraft object into a stable state record."""
    if not isinstance(raw, dict):
        return None
    nested = raw.get("flight")
    if isinstance(nested, dict):
        raw = nested

    ident = _first_text(raw, ("ident", "ident_iata", "ident_icao", "flight_number"))
    fa_flight_id = _first_text(raw, ("fa_flight_id", "inbound_fa_flight_id"))
    registration = _first_text(raw, ("registration", "tail_number", "tail"))
    scheduled_in = _first_text(
        raw, ("scheduled_in", "scheduled_on", "scheduled_arrival", "scheduled_out")
    )
    estimated_in = _first_text(
        raw, ("estimated_in", "estimated_on", "estimated_arrival", "estimated_out")
    )
    actual_in = _first_text(raw, ("actual_in", "actual_on"))

    delay_minutes: Optional[int] = None
    raw_delay = raw.get("delay_minutes")
    if isinstance(raw_delay, bool):
        raw_delay = None
    if isinstance(raw_delay, (int, float)):
        delay_minutes = int(round(raw_delay))
    elif isinstance(raw_delay, str) and raw_delay.strip():
        try:
            delay_minutes = int(round(float(raw_delay.strip())))
        except ValueError:
            delay_minutes = None
    if delay_minutes is None:
        delay_minutes = compute_delay_minutes(scheduled_in, estimated_in)
    if delay_minutes is None:
        arrival_delay = raw.get("arrival_delay")
        if isinstance(arrival_delay, (int, float)) and not isinstance(arrival_delay, bool):
            delay_minutes = int(round(arrival_delay / 60.0))

    if all(
        value is None
        for value in (
            ident,
            fa_flight_id,
            registration,
            scheduled_in,
            estimated_in,
            actual_in,
            delay_minutes,
        )
    ):
        return None

    return {
        "ident": ident,
        "fa_flight_id": fa_flight_id,
        "registration": registration,
        "scheduled_in": scheduled_in,
        "estimated_in": estimated_in,
        "actual_in": actual_in,
        "delay_minutes": delay_minutes,
    }


def extract_inbound(flight: Dict[str, Any]) -> Optional[Dict[str, Any]]:
    """Extract legacy inbound-aircraft info if a flight object includes it.

    Supports nested inbound flight objects (``inbound_faa`` / ``inbound`` /
    ``inbound_flight``), flat ``inbound_*`` fields, and ``inbound_fa_flight_id``.
    AirLabs does not provide these; live inbound detection comes from
    ``adsb.lol`` enrichment instead.
    """
    if not isinstance(flight, dict):
        return None

    raw: Optional[Dict[str, Any]] = None
    for key in ("inbound_faa", "inbound", "inbound_flight", "inbound_aircraft"):
        candidate = flight.get(key)
        if isinstance(candidate, dict):
            nested = candidate.get("flight")
            raw = nested if isinstance(nested, dict) else candidate
            break
        if isinstance(candidate, list) and candidate and isinstance(candidate[0], dict):
            raw = candidate[0]
            break
        if isinstance(candidate, str) and candidate.strip():
            raw = {"ident": candidate.strip()}
            break

    if raw is None:
        flat_mapping = {
            "registration": ("inbound_registration", "inbound_tail_number", "inbound_reg"),
            "ident": ("inbound_ident", "inbound_flight_ident"),
            "scheduled_in": (
                "inbound_scheduled_in",
                "inbound_scheduled_on",
                "inbound_scheduled_out",
            ),
            "estimated_in": (
                "inbound_estimated_in",
                "inbound_estimated_on",
                "inbound_estimated_out",
            ),
            "actual_in": ("inbound_actual_in", "inbound_actual_on"),
            "delay_minutes": ("inbound_delay_minutes", "inbound_delay"),
        }
        flat: Dict[str, Any] = {}
        for out_key, in_keys in flat_mapping.items():
            value = _first_text(flight, in_keys)
            if value is not None:
                flat[out_key] = value
        if flat:
            raw = flat
        else:
            inbound_fid = normalize_text(flight.get("inbound_fa_flight_id"))
            if inbound_fid:
                raw = {"fa_flight_id": inbound_fid}

    return normalize_inbound(raw) if raw is not None else None


# ---------------------------------------------------------------------------
# Diff engine and alerts
# ---------------------------------------------------------------------------


def is_timestamp_flicker(
    field: str,
    old_value: Optional[str],
    new_value: Optional[str],
    tolerance: int = FLICKER_TOLERANCE_SECONDS,
) -> bool:
    """True when a timestamp moved by strictly less than ``tolerance`` seconds."""
    if field not in FLICKER_FIELDS:
        return False
    old_dt = parse_iso_utc(old_value)
    new_dt = parse_iso_utc(new_value)
    if old_dt is None or new_dt is None:
        return False
    return abs((new_dt - old_dt).total_seconds()) < tolerance


def diff_snapshots(
    old_snapshot: Optional[Dict[str, Any]],
    new_snapshot: Optional[Dict[str, Any]],
    *,
    tolerance: int = FLICKER_TOLERANCE_SECONDS,
) -> Tuple[List[Change], Set[str]]:
    """Compare tracked fields and return ``(changes, ignored_flicker_fields)``."""
    old_data = old_snapshot if isinstance(old_snapshot, dict) else {}
    new_data = new_snapshot if isinstance(new_snapshot, dict) else {}
    changes: List[Change] = []
    ignored: Set[str] = set()

    for field in TRACKED_FIELDS:
        old_value = normalize_text(old_data.get(field))
        new_value = normalize_text(new_data.get(field))
        if old_value == new_value:
            continue
        if is_timestamp_flicker(field, old_value, new_value, tolerance):
            ignored.add(field)
            continue
        changes.append(Change(field=field, old=old_value, new=new_value))

    return changes, ignored


def _effective_inbound_delay(inbound: Any) -> Optional[int]:
    if not isinstance(inbound, dict):
        return None
    delay = inbound.get("delay_minutes")
    if isinstance(delay, bool) or not isinstance(delay, (int, float)):
        return None
    return int(delay)


def format_adsb_details(adsb: Any) -> Optional[str]:
    if not isinstance(adsb, dict):
        return None
    parts: List[str] = []
    callsign = normalize_text(adsb.get("callsign"))
    if callsign:
        parts.append(f"callsign {callsign}")
    altitude_ft = _number_or_int(adsb.get("altitude_ft"))
    if altitude_ft is not None:
        parts.append(f"{altitude_ft} ft")
    ground_speed_kt = _number_or_int(adsb.get("ground_speed_kt"))
    if ground_speed_kt is not None:
        parts.append(f"{ground_speed_kt} kt")
    return ", ".join(parts) or None


def describe_inbound_airborne(record: Optional[Dict[str, Any]]) -> Optional[str]:
    if not isinstance(record, dict) or not record.get("inbound_airborne"):
        return None
    inbound = record.get("inbound") if isinstance(record.get("inbound"), dict) else {}
    reference = normalize_text(inbound.get("registration")) or normalize_text(
        record.get("registration")
    )
    body = "Inbound aircraft"
    if reference:
        body += f" ({reference})"
    body += " is airborne"
    details = format_adsb_details(record.get("adsb_live"))
    if details:
        body += f" ({details})"
    return body


def build_alerts(
    ident: str,
    changes: Iterable[Change],
    previous_record: Optional[Dict[str, Any]],
    new_record: Optional[Dict[str, Any]],
    timestamp: str,
) -> List[Alert]:
    """Turn field changes and inbound-aircraft changes into push alerts."""
    previous = previous_record if isinstance(previous_record, dict) else {}
    current = new_record if isinstance(new_record, dict) else {}
    by_field = {change.field: change for change in changes}
    alerts: List[Alert] = []

    if "status" in by_field:
        change = by_field["status"]
        alerts.append(
            Alert(
                ident=ident,
                alert_type="status_change",
                title=f"{ident} status update",
                body=(
                    f"Flight status changed from {_display(change.old)} "
                    f"to {_display(change.new)}."
                ),
                timestamp=timestamp,
            )
        )

    if "gate_origin" in by_field:
        change = by_field["gate_origin"]
        alerts.append(
            Alert(
                ident=ident,
                alert_type="gate_change",
                title=f"{ident} gate change",
                body=(
                    f"Departure gate changed from {_display(change.old)} "
                    f"to {_display(change.new)}."
                ),
                timestamp=timestamp,
            )
        )

    if "terminal_origin" in by_field:
        change = by_field["terminal_origin"]
        alerts.append(
            Alert(
                ident=ident,
                alert_type="terminal_change",
                title=f"{ident} terminal change",
                body=(
                    f"Departure terminal changed from {_display(change.old)} "
                    f"to {_display(change.new)}."
                ),
                timestamp=timestamp,
            )
        )

    estimate_lines: List[str] = []
    if "estimated_out" in by_field:
        change = by_field["estimated_out"]
        estimate_lines.append(
            f"Estimated departure changed from {_display(change.old)} "
            f"to {_display(change.new)}"
        )
    if "estimated_in" in by_field:
        change = by_field["estimated_in"]
        estimate_lines.append(
            f"Estimated arrival changed from {_display(change.old)} "
            f"to {_display(change.new)}"
        )
    if estimate_lines:
        alerts.append(
            Alert(
                ident=ident,
                alert_type="estimate_change",
                title=f"{ident} time update",
                body=". ".join(estimate_lines) + ".",
                timestamp=timestamp,
            )
        )

    if "registration" in by_field:
        change = by_field["registration"]
        alerts.append(
            Alert(
                ident=ident,
                alert_type="aircraft_change",
                title=f"{ident} aircraft change",
                body=(
                    f"Aircraft tail number changed from {_display(change.old)} "
                    f"to {_display(change.new)}."
                ),
                timestamp=timestamp,
            )
        )

    old_inbound = previous.get("inbound") if isinstance(previous.get("inbound"), dict) else {}
    new_inbound = current.get("inbound") if isinstance(current.get("inbound"), dict) else {}

    old_inbound_reg = normalize_text(old_inbound.get("registration"))
    new_inbound_reg = normalize_text(new_inbound.get("registration"))
    if old_inbound_reg != new_inbound_reg and (old_inbound_reg or new_inbound_reg):
        alerts.append(
            Alert(
                ident=ident,
                alert_type="inbound_aircraft_change",
                title=f"{ident} inbound aircraft change",
                body=(
                    "Inbound aircraft tail number changed from "
                    f"{_display(old_inbound_reg)} to {_display(new_inbound_reg)}."
                ),
                timestamp=timestamp,
            )
        )

    old_delay = _effective_inbound_delay(old_inbound)
    new_delay = _effective_inbound_delay(new_inbound)
    delay_should_alert = False
    if new_delay is not None and new_delay > 0:
        if old_delay is None:
            delay_should_alert = True
        elif (
            new_delay - old_delay >= INBOUND_DELAY_ALERT_THRESHOLD_MINUTES
            or (old_delay <= 0 and new_delay >= INBOUND_DELAY_ALERT_THRESHOLD_MINUTES)
        ):
            delay_should_alert = True
    if delay_should_alert:
        inbound_ref = normalize_text(new_inbound.get("registration")) or normalize_text(
            new_inbound.get("ident")
        )
        reference = f" ({inbound_ref})" if inbound_ref else ""
        body = f"Inbound aircraft{reference} is delayed by {new_delay} min"
        if old_delay is not None:
            body += f" (was {old_delay} min)"
        alerts.append(
            Alert(
                ident=ident,
                alert_type="inbound_delay",
                title=f"{ident} inbound aircraft delay",
                body=body + ".",
                timestamp=timestamp,
            )
        )

    old_inbound_airborne = bool(previous.get("inbound_airborne"))
    new_inbound_airborne = bool(current.get("inbound_airborne"))
    inbound_context = describe_inbound_airborne(current)
    if inbound_context:
        alerts = [
            replace(alert, body=f"{alert.body} {inbound_context}.")
            for alert in alerts
        ]
    if new_inbound_airborne and not old_inbound_airborne and inbound_context:
        alerts.append(
            Alert(
                ident=ident,
                alert_type="inbound_airborne",
                title=f"{ident} inbound aircraft airborne",
                body=inbound_context + ".",
                timestamp=timestamp,
            )
        )

    return alerts


def process_flight(
    flight_config: Dict[str, Any],
    flight_data: Dict[str, Any],
    previous_state: Optional[Dict[str, Any]],
    now: datetime,
    *,
    adsb: Optional[Dict[str, Any]] = None,
) -> Tuple[Dict[str, Any], List[Alert]]:
    """Diff one normalized AirLabs flight object against prior state."""
    config = flight_config if isinstance(flight_config, dict) else {}
    flight = flight_data if isinstance(flight_data, dict) else {}
    previous = previous_state if isinstance(previous_state, dict) else {}

    ident = (
        normalize_text(config.get("ident"))
        or normalize_text(flight.get("ident"))
        or ""
    )
    now_iso = format_iso_utc(now)
    was_initialized = bool(previous.get("initialized"))

    snapshot = extract_snapshot(flight)
    for field in TRACKED_FIELDS:
        if field not in flight:
            snapshot[field] = normalize_text(previous.get(field))
    if snapshot.get("registration") is None and normalize_text(previous.get("registration")):
        snapshot["registration"] = normalize_text(previous.get("registration"))

    adsb_source = adsb if isinstance(adsb, dict) else flight.get("adsb_live")
    adsb_live = normalize_adsb_live(adsb_source)
    inbound_airborne = detect_inbound_airborne(
        ident, snapshot.get("status"), adsb_live
    )

    inbound = extract_inbound(flight)
    previous_inbound = previous.get("inbound") if isinstance(previous.get("inbound"), dict) else {}
    if inbound is None:
        inbound = previous_inbound if previous_inbound else None
    elif inbound.get("registration") is None:
        new_in_ident = normalize_text(inbound.get("ident"))
        old_in_ident = normalize_text(previous_inbound.get("ident"))
        if (
            not new_in_ident
            or not old_in_ident
            or new_in_ident == old_in_ident
        ):
            previous_reg = normalize_text(previous_inbound.get("registration"))
            if previous_reg:
                inbound["registration"] = previous_reg

    old_snapshot = {field: previous.get(field) for field in TRACKED_FIELDS}
    changes, ignored = diff_snapshots(old_snapshot, snapshot)

    raw_sources = flight.get("sources")
    if isinstance(raw_sources, list):
        sources = [
            text
            for text in (normalize_text(item) for item in raw_sources)
            if text is not None
        ]
    else:
        sources = []
    if not sources:
        sources = ["airlabs"]

    new_record: Dict[str, Any] = {
        "ident": ident,
        "date": normalize_text(config.get("date")),
        "initialized": True,
        "last_polled_at": now_iso,
        "updated_at": now_iso,
        "sources": sources,
        "cross_checked": bool(flight.get("cross_checked")),
        "origin": (
            normalize_text(flight.get("origin"))
            or normalize_text(previous.get("origin"))
        ),
        "destination": (
            normalize_text(flight.get("destination"))
            or normalize_text(previous.get("destination"))
        ),
        "scheduled_out": (
            normalize_text(flight.get("scheduled_out"))
            or normalize_text(previous.get("scheduled_out"))
        ),
        "scheduled_in": (
            normalize_text(flight.get("scheduled_in"))
            or normalize_text(previous.get("scheduled_in"))
        ),
        "gate_destination": (
            normalize_text(flight.get("gate_destination"))
            or normalize_text(previous.get("gate_destination"))
        ),
        "terminal_destination": (
            normalize_text(flight.get("terminal_destination"))
            or normalize_text(previous.get("terminal_destination"))
        ),
        "aircraft_icao": (
            normalize_text(flight.get("aircraft_icao"))
            or normalize_text(previous.get("aircraft_icao"))
        ),
        "delayed": (
            normalize_text(flight.get("delayed"))
            or normalize_text(previous.get("delayed"))
        ),
        "actual_out": normalize_text(flight.get("actual_out")),
        "actual_in": normalize_text(flight.get("actual_in")),
        "inbound": inbound,
        "adsb_live": adsb_live,
        "inbound_airborne": inbound_airborne,
    }
    for field in TRACKED_FIELDS:
        if field in ignored:
            new_record[field] = normalize_text(previous.get(field))
        else:
            new_record[field] = snapshot.get(field)

    alerts: List[Alert] = []
    if was_initialized:
        alerts = build_alerts(ident, changes, previous, new_record, now_iso)
    return new_record, alerts


# ---------------------------------------------------------------------------
# FCM HTTP v1
# ---------------------------------------------------------------------------


def build_fcm_data(alert: Alert, flight_state: Optional[Dict[str, Any]]) -> Dict[str, str]:
    record = flight_state if isinstance(flight_state, dict) else {}

    def text(value: Any) -> str:
        if value is None:
            return ""
        return value if isinstance(value, str) else str(value)

    return {
        "ident": text(alert.ident),
        "alert_type": text(alert.alert_type),
        "title": text(alert.title),
        "body": text(alert.body),
        "status": text(record.get("status")),
        "gate_origin": text(record.get("gate_origin")),
        "terminal_origin": text(record.get("terminal_origin")),
        "estimated_out": text(record.get("estimated_out")),
        "estimated_in": text(record.get("estimated_in")),
        "registration": text(record.get("registration")),
        "timestamp": text(alert.timestamp),
    }


def build_fcm_message(
    alert: Alert,
    flight_state: Optional[Dict[str, Any]],
    device_token: str,
) -> Dict[str, Any]:
    data = build_fcm_data(alert, flight_state)
    return {
        "token": device_token,
        "notification": {"title": alert.title, "body": alert.body},
        "data": data,
        "android": {
            "priority": "high",
            "notification": {
                "channel_id": FCM_ANDROID_CHANNEL_ID,
                "sound": "default",
            },
        },
    }


def parse_service_account_info(value: Any) -> Dict[str, Any]:
    if isinstance(value, dict):
        info = value
    elif isinstance(value, str):
        if not value.strip():
            raise ValueError("FCM_SERVICE_ACCOUNT_JSON is empty")
        info = json.loads(value)
    else:
        raise ValueError("FCM service account must be a JSON object or JSON string")
    if not isinstance(info, dict):
        raise ValueError("FCM service account JSON must be an object")
    if not normalize_text(info.get("project_id")):
        raise ValueError("FCM service account JSON is missing project_id")
    return info


def get_fcm_access_token(service_account_info: Dict[str, Any]) -> str:
    from google.auth.transport.requests import Request
    from google.oauth2 import service_account

    credentials = service_account.Credentials.from_service_account_info(
        service_account_info, scopes=[FCM_SCOPE]
    )
    credentials.refresh(Request())
    token = getattr(credentials, "token", None)
    if not token:
        raise RuntimeError("google-auth returned an empty FCM access token")
    return token


def send_fcm_message(
    message: Dict[str, Any],
    service_account_info: Any,
    *,
    session: Any = None,
    timeout: int = FCM_TIMEOUT_SECONDS,
    access_token: Optional[str] = None,
) -> Dict[str, Any]:
    info = parse_service_account_info(service_account_info)
    token = access_token or get_fcm_access_token(info)
    url = FCM_ENDPOINT.format(project_id=normalize_text(info.get("project_id")))
    http = session or requests
    response = http.post(
        url,
        headers={
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json; charset=utf-8",
        },
        json={"message": message},
        timeout=timeout,
    )
    response.raise_for_status()
    try:
        payload = response.json()
    except ValueError:
        return {}
    return payload if isinstance(payload, dict) else {}


# ---------------------------------------------------------------------------
# Orchestration
# ---------------------------------------------------------------------------


def run_poll(
    flights: Iterable[Dict[str, Any]],
    state: Dict[str, Any],
    *,
    now: datetime,
    api_key: str,
    session: Any = None,
    on_alert: Optional[Any] = None,
) -> Dict[str, Any]:
    """Poll every due, active flight in ``flights`` and mutate ``state``."""
    summary: Dict[str, Any] = {"polled": [], "skipped": [], "alerts": [], "errors": []}
    http = session or requests.Session()

    for config in flights or []:
        if not isinstance(config, dict):
            continue
        ident = normalize_text(config.get("ident"))
        if not ident:
            LOGGER.warning("Skipping flight entry without an ident: %r", config)
            continue
        if config.get("active", True) is False:
            summary["skipped"].append(ident)
            LOGGER.info("Skipping inactive flight %s", ident)
            continue

        key = flight_key(ident, config.get("date"))
        previous = state.get(key)
        if not isinstance(previous, dict):
            previous = {}

        if not should_poll(previous, now):
            summary["skipped"].append(ident)
            LOGGER.info("Skipping %s (adaptive cost guard: not due yet)", ident)
            continue

        try:
            api_flights = fetch_flights(
                ident, api_key, session=http, date=config.get("date")
            )
        except Exception as exc:  # noqa: BLE001 - one bad flight must not stop the run
            summary["errors"].append(f"{ident}: fetch failed: {exc}")
            LOGGER.error("Failed to fetch %s: %s", ident, exc)
            continue

        flight = api_flights[0] if api_flights else None
        if flight is None:
            summary["skipped"].append(ident)
            LOGGER.warning(
                "No AirLabs flight found for %s on %s", ident, config.get("date")
            )
            minimal = dict(previous)
            minimal.setdefault("ident", ident)
            minimal["date"] = normalize_text(config.get("date"))
            minimal["last_polled_at"] = format_iso_utc(now)
            state[key] = minimal
            continue

        registration = normalize_text(flight.get("registration")) or normalize_text(
            previous.get("registration")
        )
        adsb = fetch_adsb_aircraft(registration, session=http) if registration else None
        new_record, alerts = process_flight(config, flight, previous, now, adsb=adsb)
        state[key] = new_record
        summary["polled"].append(ident)
        LOGGER.info("Polled %s (%d alert(s))", ident, len(alerts))

        for alert in alerts:
            summary["alerts"].append(alert)
            if on_alert is not None:
                try:
                    on_alert(alert, new_record)
                except Exception as exc:  # noqa: BLE001
                    summary["errors"].append(f"{ident}: alert delivery failed: {exc}")
                    LOGGER.error("Failed to deliver alert for %s: %s", ident, exc)

    return summary


def load_json_file(path: Path, default: Any) -> Any:
    try:
        with path.open("r", encoding="utf-8") as handle:
            return json.load(handle)
    except FileNotFoundError:
        return default


def save_state_file(path: Path, state: Dict[str, Any]) -> bool:
    """Atomically write state.json; return True only if the file changed."""
    serialized = json.dumps(state, indent=2, sort_keys=True, ensure_ascii=False) + "\n"
    if path.exists():
        try:
            if path.read_text(encoding="utf-8") == serialized:
                return False
        except OSError:
            pass
    path.parent.mkdir(parents=True, exist_ok=True)
    temp_path = path.with_suffix(path.suffix + ".tmp")
    temp_path.write_text(serialized, encoding="utf-8")
    temp_path.replace(path)
    return True


def main() -> int:
    logging.basicConfig(
        level=(os.environ.get("LOG_LEVEL") or "INFO").upper(),
        format="%(asctime)s %(levelname)s %(message)s",
    )
    base_dir = Path(__file__).resolve().parent
    flights_path = base_dir / "flights.json"
    state_path = base_dir / "state.json"

    try:
        flights = load_json_file(flights_path, [])
    except (OSError, json.JSONDecodeError) as exc:
        LOGGER.error("Failed to read %s: %s", flights_path, exc)
        return 1
    if not isinstance(flights, list):
        LOGGER.error("%s must contain a JSON array", flights_path)
        return 1

    try:
        state = load_json_file(state_path, {})
    except (OSError, json.JSONDecodeError) as exc:
        LOGGER.error("Failed to read %s: %s", state_path, exc)
        return 1
    if not isinstance(state, dict):
        LOGGER.error("%s must contain a JSON object", state_path)
        return 1

    api_key = (os.environ.get("AIRLABS_API_KEY") or "").strip()
    if not api_key:
        LOGGER.error("AIRLABS_API_KEY is not set")
        return 1

    device_token = (os.environ.get("FCM_DEVICE_TOKEN") or "").strip()
    raw_service_account = (os.environ.get("FCM_SERVICE_ACCOUNT_JSON") or "").strip()
    service_account_info: Optional[Dict[str, Any]] = None
    if raw_service_account:
        try:
            service_account_info = parse_service_account_info(raw_service_account)
        except (ValueError, json.JSONDecodeError) as exc:
            LOGGER.error("Invalid FCM_SERVICE_ACCOUNT_JSON: %s", exc)
            return 1

    session = requests.Session()

    def on_alert(alert: Alert, record: Dict[str, Any]) -> None:
        if not device_token or service_account_info is None:
            raise RuntimeError(
                "FCM_DEVICE_TOKEN and FCM_SERVICE_ACCOUNT_JSON are required to send alerts"
            )
        message = build_fcm_message(alert, record, device_token)
        send_fcm_message(message, service_account_info, session=session)

    now = utc_now()
    summary = run_poll(
        flights,
        state,
        now=now,
        api_key=api_key,
        session=session,
        on_alert=on_alert,
    )

    try:
        changed = save_state_file(state_path, state)
    except OSError as exc:
        LOGGER.error("Failed to write %s: %s", state_path, exc)
        return 1

    LOGGER.info(
        "Poll complete: %d polled, %d skipped, %d alert(s), %d error(s); state %s",
        len(summary["polled"]),
        len(summary["skipped"]),
        len(summary["alerts"]),
        len(summary["errors"]),
        "updated" if changed else "unchanged",
    )
    for error in summary["errors"]:
        LOGGER.error("Run error: %s", error)
    return 1 if summary["errors"] else 0


if __name__ == "__main__":
    sys.exit(main())
