import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import poll_flights as pf  # noqa: E402


NOW = datetime(2026, 12, 22, 12, 0, 0, tzinfo=timezone.utc)
CONFIG = {"ident": "AI101", "date": "2026-12-24", "active": True}
STATE_KEY = "AI101:2026-12-24"


def iso(value: datetime) -> str:
    return pf.format_iso_utc(value)


def make_flight(**overrides):
    flight = {
        "ident": "AI101",
        "registration": "VT-ABC",
        "status": "Scheduled",
        "gate_origin": "A1",
        "terminal_origin": "2",
        "scheduled_out": "2026-12-24T10:00:00Z",
        "estimated_out": "2026-12-24T10:00:00Z",
        "scheduled_in": "2026-12-24T13:00:00Z",
        "estimated_in": "2026-12-24T13:00:00Z",
        "actual_out": None,
        "actual_in": None,
        "origin": "DEL",
        "destination": "BOM",
    }
    flight.update(overrides)
    return flight


def make_airlabs_flight(**overrides):
    raw = {
        "flight_iata": "AI101",
        "status": "scheduled",
        "dep_gate": "A1",
        "dep_terminal": "2",
        "dep_time_utc": "2026-12-24 10:00",
        "dep_estimated_utc": "2026-12-24 10:00",
        "arr_time_utc": "2026-12-24 13:00",
        "arr_estimated_utc": "2026-12-24 13:00",
        "reg_number": "VT-ABC",
        "dep_iata": "DEL",
        "arr_iata": "BOM",
    }
    raw.update(overrides)
    return raw


def to_airlabs(flight):
    mapping = (
        ("flight_iata", "ident"),
        ("status", "status"),
        ("dep_gate", "gate_origin"),
        ("dep_terminal", "terminal_origin"),
        ("dep_time_utc", "scheduled_out"),
        ("dep_estimated_utc", "estimated_out"),
        ("arr_time_utc", "scheduled_in"),
        ("arr_estimated_utc", "estimated_in"),
        ("dep_actual_utc", "actual_out"),
        ("arr_actual_utc", "actual_in"),
        ("reg_number", "registration"),
        ("dep_iata", "origin"),
        ("arr_iata", "destination"),
    )
    raw = {}
    for airlabs_key, field in mapping:
        value = flight.get(field)
        if value is not None:
            raw[airlabs_key] = value
    raw.setdefault("flight_iata", "AI101")
    return raw


def poll_responses(flight=None, adsb_payload=None):
    flight = flight if flight is not None else make_flight()
    responses = [FakeResponse({"response": to_airlabs(flight)})]
    if flight.get("registration"):
        responses.append(FakeResponse(adsb_payload if adsb_payload is not None else {"ac": []}))
    return responses


class FakeResponse:
    def __init__(self, payload, status_code=200):
        self._payload = payload
        self.status_code = status_code

    def json(self):
        return self._payload

    def raise_for_status(self):
        if self.status_code >= 400:
            raise RuntimeError(f"HTTP {self.status_code}")


class FakeSession:
    def __init__(self, get_responses=None, post_response=None):
        self.get_responses = list(get_responses or [])
        self.get_calls = []
        self.post_calls = []
        self.post_response = post_response or FakeResponse(
            {"name": "projects/test/messages/123"}
        )

    def get(self, url, **kwargs):
        self.get_calls.append((url, kwargs))
        if not self.get_responses:
            raise AssertionError(f"Unexpected GET {url}")
        response = self.get_responses.pop(0)
        if isinstance(response, Exception):
            raise response
        return response

    def post(self, url, **kwargs):
        self.post_calls.append((url, kwargs))
        return self.post_response


# ---------------------------------------------------------------------------
# Adaptive polling cost guard
# ---------------------------------------------------------------------------


@pytest.mark.parametrize(
    "hours_out,last_polled_hours_ago,expected",
    [
        (48, None, True),          # never polled -> poll
        (48, 11, False),           # >24h: skip within 12h
        (48, 11.99, False),
        (48, 12, True),            # >24h: 12h elapsed -> poll
        (48, 13, True),
        (25, 11, False),
        (24, 0.25, False),         # exactly 24h falls in 30-minute tier
        (24, 0.5, True),
        (10, 0.4, False),          # 4h-24h: 24 minutes ago -> skip
        (10, 0.5, True),           # 4h-24h: 30 minutes ago -> poll
        (4, 0.1, False),           # exactly 4h still in 30-minute tier
        (4, 0.5, True),
        (3.99, 0.01, True),        # <4h: poll every run
        (0.5, 0.0, True),
        (-2, 0.0, True),           # scheduled time in the past
        (10, None, True),
    ],
)
def test_adaptive_polling_tiers(hours_out, last_polled_hours_ago, expected):
    record = {"scheduled_out": iso(NOW + timedelta(hours=hours_out))}
    if last_polled_hours_ago is not None:
        record["last_polled_at"] = iso(NOW - timedelta(hours=last_polled_hours_ago))
    assert pf.should_poll(record, NOW) is expected


def test_adaptive_polling_without_schedule_always_polls():
    assert pf.should_poll({}, NOW) is True
    assert pf.should_poll({"last_polled_at": iso(NOW)}, NOW) is True
    assert pf.should_poll({"scheduled_out": "not-a-date"}, NOW) is True


def test_adaptive_polling_invalid_last_polled_always_polls():
    record = {
        "scheduled_out": iso(NOW + timedelta(hours=48)),
        "last_polled_at": "garbage",
    }
    assert pf.should_poll(record, NOW) is True


def test_polling_interval_values():
    assert (
        pf.polling_interval_seconds(
            {"scheduled_out": iso(NOW + timedelta(hours=48))}, NOW
        )
        == 12 * 60 * 60
    )
    assert (
        pf.polling_interval_seconds(
            {"scheduled_out": iso(NOW + timedelta(hours=10))}, NOW
        )
        == 30 * 60
    )
    assert (
        pf.polling_interval_seconds(
            {"scheduled_out": iso(NOW + timedelta(hours=1))}, NOW
        )
        == 0
    )


def test_airborne_via_actual_out_without_actual_in_always_polls():
    record = {
        "scheduled_out": iso(NOW + timedelta(hours=30)),
        "last_polled_at": iso(NOW - timedelta(minutes=1)),
        "actual_out": iso(NOW - timedelta(minutes=20)),
        "actual_in": None,
        "status": "Scheduled",
    }
    assert pf.is_airborne(record) is True
    assert pf.polling_interval_seconds(record, NOW) == 0
    assert pf.should_poll(record, NOW) is True


@pytest.mark.parametrize(
    "status",
    ["En Route", "en route / on time", "Airborne", "In Air", "Departed"],
)
def test_airborne_via_status_always_polls(status):
    record = {
        "scheduled_out": iso(NOW + timedelta(hours=30)),
        "last_polled_at": iso(NOW - timedelta(minutes=1)),
        "status": status,
        "actual_out": None,
        "actual_in": None,
    }
    assert pf.is_airborne(record) is True
    assert pf.should_poll(record, NOW) is True


def test_airborne_status_with_actual_in_is_not_airborne():
    record = {
        "scheduled_out": iso(NOW + timedelta(hours=10)),
        "last_polled_at": iso(NOW - timedelta(minutes=5)),
        "actual_out": iso(NOW - timedelta(hours=1)),
        "actual_in": iso(NOW - timedelta(minutes=1)),
        "status": "Landed",
    }
    assert pf.is_airborne(record) is False
    assert pf.should_poll(record, NOW) is False


# ---------------------------------------------------------------------------
# Diff engine
# ---------------------------------------------------------------------------


def test_diff_engine_detects_all_tracked_fields():
    old = {
        "status": "Scheduled",
        "gate_origin": "A1",
        "terminal_origin": "2",
        "estimated_out": "2026-12-24T10:00:00Z",
        "estimated_in": "2026-12-24T13:00:00Z",
        "registration": "VT-ABC",
    }
    new = {
        "status": "Delayed",
        "gate_origin": "B7",
        "terminal_origin": "3",
        "estimated_out": "2026-12-24T10:30:00Z",
        "estimated_in": "2026-12-24T13:20:00Z",
        "registration": "VT-XYZ",
    }
    changes, ignored = pf.diff_snapshots(old, new)
    assert ignored == set()
    by_field = {change.field: change for change in changes}
    assert set(by_field) == set(pf.TRACKED_FIELDS)
    assert by_field["status"] == pf.Change("status", "Scheduled", "Delayed")
    assert by_field["gate_origin"] == pf.Change("gate_origin", "A1", "B7")
    assert by_field["terminal_origin"] == pf.Change("terminal_origin", "2", "3")
    assert by_field["estimated_out"].new == "2026-12-24T10:30:00Z"
    assert by_field["estimated_in"].new == "2026-12-24T13:20:00Z"
    assert by_field["registration"] == pf.Change("registration", "VT-ABC", "VT-XYZ")


def test_diff_engine_no_changes():
    old = {
        "status": "Scheduled",
        "gate_origin": "A1",
        "terminal_origin": None,
        "estimated_out": None,
        "estimated_in": "2026-12-24T13:00:00Z",
        "registration": "VT-ABC",
    }
    new = dict(old, terminal_origin="", gate_origin=" A1 ")
    changes, ignored = pf.diff_snapshots(old, new)
    assert changes == []
    assert ignored == set()


def test_diff_engine_handles_assignments_from_none():
    old = {
        "status": None,
        "gate_origin": None,
        "terminal_origin": None,
        "estimated_out": None,
        "estimated_in": None,
        "registration": None,
    }
    new = {
        "status": "Scheduled",
        "gate_origin": "A1",
        "terminal_origin": "2",
        "estimated_out": "2026-12-24T10:00:00Z",
        "estimated_in": "2026-12-24T13:00:00Z",
        "registration": "VT-ABC",
    }
    changes, ignored = pf.diff_snapshots(old, new)
    assert len(changes) == 6
    assert ignored == set()


# ---------------------------------------------------------------------------
# Timestamp flicker deduplication (< 5 minutes)
# ---------------------------------------------------------------------------


@pytest.mark.parametrize(
    "field,old,new,should_ignore",
    [
        # estimated_out flickers
        (
            "estimated_out",
            "2026-12-24T10:00:00Z",
            "2026-12-24T10:04:59Z",
            True,
        ),
        (
            "estimated_out",
            "2026-12-24T10:05:00Z",
            "2026-12-24T10:00:01Z",
            True,
        ),
        ("estimated_out", "2026-12-24T10:00:00Z", "2026-12-24T10:05:00Z", False),
        ("estimated_out", "2026-12-24T10:05:00Z", "2026-12-24T10:00:00Z", False),
        ("estimated_out", "2026-12-24T10:00:00Z", "2026-12-24T10:10:00Z", False),
        # estimated_in flickers
        (
            "estimated_in",
            "2026-12-24T13:00:00Z",
            "2026-12-24T13:03:00Z",
            True,
        ),
        (
            "estimated_in",
            "2026-12-24T13:00:00Z",
            "2026-12-24T13:05:00Z",
            False,
        ),
        # Unparseable / missing timestamps are meaningful changes
        ("estimated_out", None, "2026-12-24T10:00:00Z", False),
        ("estimated_in", "TBD", "2026-12-24T13:00:00Z", False),
        # Non-timestamp fields are never flicker
        ("status", "Scheduled", "Delayed", False),
        ("registration", "VT-ABC", "VT-XYZ", False),
    ],
)
def test_timestamp_flicker_dedup(field, old, new, should_ignore):
    assert (
        pf.is_timestamp_flicker(field, old, new, pf.FLICKER_TOLERANCE_SECONDS)
        is should_ignore
    )


def test_flicker_is_ignored_by_diff_and_baseline_is_preserved():
    baseline, alerts = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    assert alerts == []

    flickered = make_flight(estimated_out="2026-12-24T10:04:00Z")
    record, alerts = pf.process_flight(CONFIG, flickered, baseline, NOW + timedelta(minutes=10))
    assert alerts == []
    assert record["estimated_out"] == "2026-12-24T10:00:00Z"

    real_change = make_flight(estimated_out="2026-12-24T10:05:00Z")
    record2, alerts2 = pf.process_flight(CONFIG, real_change, record, NOW + timedelta(minutes=20))
    assert [alert.alert_type for alert in alerts2] == ["estimate_change"]
    assert record2["estimated_out"] == "2026-12-24T10:05:00Z"


def test_flicker_ignored_while_other_change_alerts():
    baseline, _ = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    changed = make_flight(
        status="En Route",
        estimated_in="2026-12-24T13:02:00Z",
    )
    record, alerts = pf.process_flight(CONFIG, changed, baseline, NOW + timedelta(minutes=10))
    assert [alert.alert_type for alert in alerts] == ["status_change"]
    assert record["estimated_in"] == "2026-12-24T13:00:00Z"


def test_estimated_in_flicker_and_real_change():
    baseline, _ = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    flickered = make_flight(estimated_in="2026-12-24T12:56:00Z")
    record, alerts = pf.process_flight(CONFIG, flickered, baseline, NOW)
    assert alerts == []
    assert record["estimated_in"] == "2026-12-24T13:00:00Z"

    delayed = make_flight(estimated_in="2026-12-24T13:15:00Z")
    _, alerts = pf.process_flight(CONFIG, delayed, record, NOW)
    assert [alert.alert_type for alert in alerts] == ["estimate_change"]
    assert "13:15:00Z" in alerts[0].body


# ---------------------------------------------------------------------------
# Tail number and inbound aircraft tracking
# ---------------------------------------------------------------------------


def test_first_poll_stores_baseline_without_alerts():
    record, alerts = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    assert alerts == []
    assert record["initialized"] is True
    assert record["registration"] == "VT-ABC"
    assert record["status"] == "Scheduled"
    assert record["last_polled_at"] == iso(NOW)
    assert record["scheduled_out"] == "2026-12-24T10:00:00Z"


def test_tail_number_change_produces_aircraft_alert():
    baseline, _ = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    record, alerts = pf.process_flight(
        CONFIG,
        make_flight(registration="VT-XYZ"),
        baseline,
        NOW + timedelta(minutes=10),
    )
    assert record["registration"] == "VT-XYZ"
    assert [alert.alert_type for alert in alerts] == ["aircraft_change"]
    assert "VT-ABC" in alerts[0].body
    assert "VT-XYZ" in alerts[0].body


def test_missing_registration_preserves_previous_tail_number():
    baseline, _ = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    record, alerts = pf.process_flight(
        CONFIG,
        make_flight(registration=None),
        baseline,
        NOW + timedelta(minutes=10),
    )
    assert alerts == []
    assert record["registration"] == "VT-ABC"


def test_extract_inbound_from_nested_inbound_faa():
    flight = make_flight(
        inbound_faa={
            "ident": "AI100",
            "registration": "VT-INB",
            "scheduled_in": "2026-12-24T08:00:00Z",
            "estimated_in": "2026-12-24T08:25:00Z",
        }
    )
    inbound = pf.extract_inbound(flight)
    assert inbound["ident"] == "AI100"
    assert inbound["registration"] == "VT-INB"
    assert inbound["delay_minutes"] == 25
    assert inbound["scheduled_in"] == "2026-12-24T08:00:00Z"
    assert inbound["estimated_in"] == "2026-12-24T08:25:00Z"


def test_extract_inbound_from_flat_fields_and_inbound_fa_flight_id():
    assert pf.extract_inbound(make_flight(inbound_fa_flight_id="AI100-123")) == {
        "ident": None,
        "fa_flight_id": "AI100-123",
        "registration": None,
        "scheduled_in": None,
        "estimated_in": None,
        "actual_in": None,
        "delay_minutes": None,
    }

    flat = pf.extract_inbound(
        make_flight(
            inbound_ident="AI100",
            inbound_registration="VT-INB",
            inbound_scheduled_in="2026-12-24T08:00:00Z",
            inbound_estimated_in="2026-12-24T08:10:00Z",
        )
    )
    assert flat["ident"] == "AI100"
    assert flat["registration"] == "VT-INB"
    assert flat["delay_minutes"] == 10


def test_extract_inbound_returns_none_when_unavailable():
    assert pf.extract_inbound(make_flight()) is None


def test_inbound_tail_number_change_alerts():
    base_flight = make_flight(
        inbound_faa={
            "ident": "AI100",
            "registration": "VT-IN1",
            "scheduled_in": "2026-12-24T08:00:00Z",
            "estimated_in": "2026-12-24T08:00:00Z",
        }
    )
    baseline, alerts = pf.process_flight(CONFIG, base_flight, {}, NOW)
    assert alerts == []
    assert baseline["inbound"]["registration"] == "VT-IN1"

    changed_flight = make_flight(
        inbound_faa={
            "ident": "AI100",
            "registration": "VT-IN2",
            "scheduled_in": "2026-12-24T08:00:00Z",
            "estimated_in": "2026-12-24T08:00:00Z",
        }
    )
    record, alerts = pf.process_flight(CONFIG, changed_flight, baseline, NOW + timedelta(minutes=10))
    assert record["inbound"]["registration"] == "VT-IN2"
    assert [alert.alert_type for alert in alerts] == ["inbound_aircraft_change"]
    assert "VT-IN1" in alerts[0].body
    assert "VT-IN2" in alerts[0].body


def test_inbound_delay_alert_threshold_and_dedup():
    def inbound_flight(delay_minutes):
        estimated = datetime(2026, 12, 24, 8, 0, tzinfo=timezone.utc) + timedelta(
            minutes=delay_minutes
        )
        return make_flight(
            inbound_faa={
                "ident": "AI100",
                "registration": "VT-IN1",
                "scheduled_in": "2026-12-24T08:00:00Z",
                "estimated_in": iso(estimated),
            }
        )

    baseline, alerts = pf.process_flight(CONFIG, inbound_flight(10), {}, NOW)
    assert alerts == []
    assert baseline["inbound"]["delay_minutes"] == 10

    # Unchanged inbound delay should not alert.
    record, alerts = pf.process_flight(CONFIG, inbound_flight(10), baseline, NOW)
    assert alerts == []
    assert record["inbound"]["delay_minutes"] == 10

    # Small improvement / jitter (< 5 minutes) should not alert.
    record2, alerts = pf.process_flight(CONFIG, inbound_flight(13), baseline, NOW)
    assert alerts == []
    assert record2["inbound"]["delay_minutes"] == 13

    # Meaningful inbound delay increase (>= 5 minutes) alerts.
    record3, alerts = pf.process_flight(CONFIG, inbound_flight(25), record2, NOW)
    assert [alert.alert_type for alert in alerts] == ["inbound_delay"]
    assert "25 min" in alerts[0].body
    assert "was 13 min" in alerts[0].body
    assert record3["inbound"]["delay_minutes"] == 25


def test_inbound_delay_appearing_first_time_alerts():
    baseline, _ = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    assert baseline["inbound"] is None

    delayed_inbound = make_flight(
        inbound_faa={
            "ident": "AI100",
            "registration": "VT-IN1",
            "scheduled_in": "2026-12-24T08:00:00Z",
            "estimated_in": "2026-12-24T08:20:00Z",
        }
    )
    record, alerts = pf.process_flight(CONFIG, delayed_inbound, baseline, NOW)
    assert record["inbound"]["delay_minutes"] == 20
    types = [alert.alert_type for alert in alerts]
    assert "inbound_delay" in types


def test_inbound_info_preserved_when_response_omits_it():
    baseline_flight = make_flight(
        inbound_faa={
            "ident": "AI100",
            "registration": "VT-IN1",
            "scheduled_in": "2026-12-24T08:00:00Z",
            "estimated_in": "2026-12-24T08:05:00Z",
        }
    )
    baseline, _ = pf.process_flight(CONFIG, baseline_flight, {}, NOW)
    record, alerts = pf.process_flight(CONFIG, make_flight(), baseline, NOW)
    assert alerts == []
    assert record["inbound"]["registration"] == "VT-IN1"
    assert record["inbound"]["delay_minutes"] == 5


# ---------------------------------------------------------------------------
# Alert generation and FCM formatting
# ---------------------------------------------------------------------------


def test_build_alerts_for_status_gate_terminal_estimate_registration():
    baseline, _ = pf.process_flight(CONFIG, make_flight(), {}, NOW)
    changed = make_flight(
        status="Delayed",
        gate_origin="B2",
        terminal_origin="4",
        estimated_out="2026-12-24T10:30:00Z",
        estimated_in="2026-12-24T13:45:00Z",
        registration="VT-NEW",
    )
    record, alerts = pf.process_flight(CONFIG, changed, baseline, NOW + timedelta(minutes=5))
    assert record["status"] == "Delayed"
    by_type = {alert.alert_type: alert for alert in alerts}
    assert set(by_type) == {
        "status_change",
        "gate_change",
        "terminal_change",
        "estimate_change",
        "aircraft_change",
    }
    assert "Delayed" in by_type["status_change"].body
    assert "B2" in by_type["gate_change"].body
    assert "4" in by_type["terminal_change"].body
    assert "Estimated departure" in by_type["estimate_change"].body
    assert "Estimated arrival" in by_type["estimate_change"].body
    assert "VT-NEW" in by_type["aircraft_change"].body
    for alert in alerts:
        assert alert.ident == "AI101"
        assert alert.timestamp == iso(NOW + timedelta(minutes=5))


def test_build_fcm_message_contains_required_fields():
    alert = pf.Alert(
        ident="AI101",
        alert_type="gate_change",
        title="AI101 gate change",
        body="Departure gate changed from A1 to B2.",
        timestamp="2026-12-22T12:00:00Z",
    )
    record = {
        "status": "Delayed",
        "gate_origin": "B2",
        "terminal_origin": "3",
        "estimated_out": "2026-12-24T10:30:00Z",
        "estimated_in": "2026-12-24T13:20:00Z",
        "registration": "VT-ABC",
    }
    message = pf.build_fcm_message(alert, record, "device-token-123")

    assert message["token"] == "device-token-123"
    assert message["notification"] == {
        "title": "AI101 gate change",
        "body": "Departure gate changed from A1 to B2.",
    }
    assert message["android"]["priority"] == "high"
    assert message["android"]["notification"]["channel_id"] == "flight_alerts"
    assert message["android"]["notification"]["sound"] == "default"

    expected_data_keys = {
        "ident",
        "alert_type",
        "title",
        "body",
        "status",
        "gate_origin",
        "terminal_origin",
        "estimated_out",
        "estimated_in",
        "registration",
        "timestamp",
    }
    assert set(message["data"]) == expected_data_keys
    assert all(isinstance(value, str) for value in message["data"].values())
    assert message["data"] == {
        "ident": "AI101",
        "alert_type": "gate_change",
        "title": "AI101 gate change",
        "body": "Departure gate changed from A1 to B2.",
        "status": "Delayed",
        "gate_origin": "B2",
        "terminal_origin": "3",
        "estimated_out": "2026-12-24T10:30:00Z",
        "estimated_in": "2026-12-24T13:20:00Z",
        "registration": "VT-ABC",
        "timestamp": "2026-12-22T12:00:00Z",
    }


def test_build_fcm_message_converts_missing_values_to_empty_strings():
    alert = pf.Alert(
        ident="AI101",
        alert_type="status_change",
        title="AI101 status update",
        body="Status changed.",
        timestamp="2026-12-22T12:00:00Z",
    )
    message = pf.build_fcm_message(alert, {"status": None, "registration": None}, "token")
    assert message["data"]["status"] == ""
    assert message["data"]["gate_origin"] == ""
    assert message["data"]["terminal_origin"] == ""
    assert message["data"]["estimated_out"] == ""
    assert message["data"]["estimated_in"] == ""
    assert message["data"]["registration"] == ""


def test_send_fcm_message_posts_v1_request(monkeypatch):
    monkeypatch.setattr(pf, "get_fcm_access_token", lambda info: "access-token-xyz")
    session = FakeSession()
    service_account = {
        "project_id": "flighty-lite-123",
        "private_key": "-----BEGIN PRIVATE KEY-----\n...\n-----END PRIVATE KEY-----\n",
        "client_email": "firebase-adminsdk@flighty-lite-123.iam.gserviceaccount.com",
    }
    message = {"token": "device-token", "notification": {"title": "T", "body": "B"}}

    result = pf.send_fcm_message(message, service_account, session=session)

    assert result == {"name": "projects/test/messages/123"}
    assert len(session.post_calls) == 1
    url, kwargs = session.post_calls[0]
    assert url == "https://fcm.googleapis.com/v1/projects/flighty-lite-123/messages:send"
    assert kwargs["headers"]["Authorization"] == "Bearer access-token-xyz"
    assert kwargs["headers"]["Content-Type"].startswith("application/json")
    assert kwargs["json"] == {"message": message}


def test_send_fcm_message_accepts_json_string_service_account(monkeypatch):
    monkeypatch.setattr(pf, "get_fcm_access_token", lambda info: "token")
    session = FakeSession()
    raw = json.dumps({"project_id": "proj-1"})
    pf.send_fcm_message({"token": "t"}, raw, session=session)
    assert session.post_calls[0][0].endswith("/projects/proj-1/messages:send")


def test_send_fcm_message_raises_on_http_error(monkeypatch):
    monkeypatch.setattr(pf, "get_fcm_access_token", lambda info: "token")
    session = FakeSession(post_response=FakeResponse({}, status_code=403))
    with pytest.raises(RuntimeError, match="HTTP 403"):
        pf.send_fcm_message({"token": "t"}, {"project_id": "proj-1"}, session=session)


def test_parse_service_account_info_validation():
    assert pf.parse_service_account_info('{"project_id": "p"}') == {"project_id": "p"}
    with pytest.raises(ValueError):
        pf.parse_service_account_info("not json")
    with pytest.raises(ValueError):
        pf.parse_service_account_info("[]")
    with pytest.raises(ValueError):
        pf.parse_service_account_info('{"client_email": "x"}')
    with pytest.raises(ValueError):
        pf.parse_service_account_info("")


# ---------------------------------------------------------------------------
# AirLabs fetching / normalization / selection
# ---------------------------------------------------------------------------


def test_fetch_flights_sends_api_key_and_normalizes_airlabs_response():
    session = FakeSession(
        get_responses=[FakeResponse({"response": make_airlabs_flight()})]
    )
    flights = pf.fetch_flights("AI101", "secret-key", session=session)
    assert len(flights) == 1
    flight = flights[0]
    assert flight["ident"] == "AI101"
    assert flight["status"] == "scheduled"
    assert flight["gate_origin"] == "A1"
    assert flight["terminal_origin"] == "2"
    assert flight["scheduled_out"] == "2026-12-24T10:00:00Z"
    assert flight["estimated_out"] == "2026-12-24T10:00:00Z"
    assert flight["estimated_in"] == "2026-12-24T13:00:00Z"
    assert flight["registration"] == "VT-ABC"
    assert flight["origin"] == "DEL"
    assert flight["destination"] == "BOM"

    url, kwargs = session.get_calls[0]
    assert url.startswith("https://airlabs.co/api/v9/flight?")
    assert "flight_iata=AI101" in url
    assert "api_key=secret-key" in url
    assert "x-apikey" not in (kwargs.get("headers") or {})
    assert kwargs["timeout"] == pf.AIRLABS_TIMEOUT_SECONDS


def test_normalize_airlabs_flight_uses_fallbacks():
    raw = make_airlabs_flight(
        dep_time_utc=None,
        dep_time="2026-12-24 09:30",
        dep_estimated_utc=None,
        dep_estimated=None,
        dep_actual_utc="2026-12-24 10:15",
        arr_estimated_utc=None,
        arr_estimated="2026-12-24 13:20",
        arr_actual_utc=None,
        arr_time_utc=None,
        arr_time="2026-12-24 13:00",
    )
    raw.pop("dep_time_utc")
    raw.pop("dep_estimated_utc")
    raw.pop("arr_estimated_utc")
    raw.pop("arr_time_utc")
    flight = pf.normalize_airlabs_flight(raw)
    assert flight["scheduled_out"] == "2026-12-24T09:30:00Z"
    assert flight["estimated_out"] == "2026-12-24T10:15:00Z"
    assert flight["actual_out"] == "2026-12-24T10:15:00Z"
    assert flight["estimated_in"] == "2026-12-24T13:20:00Z"
    assert flight["scheduled_in"] == "2026-12-24T13:00:00Z"

    actual_only = pf.normalize_airlabs_flight(
        {
            "flight_iata": "AI101",
            "status": "landed",
            "dep_time_utc": "2026-12-24 10:00",
            "dep_actual_utc": "2026-12-24 10:10",
            "arr_actual_utc": int(
                datetime(2026, 12, 24, 13, 30, tzinfo=timezone.utc).timestamp()
            ),
        }
    )
    assert actual_only["estimated_out"] == "2026-12-24T10:10:00Z"
    assert actual_only["estimated_in"] == "2026-12-24T13:30:00Z"
    assert actual_only["actual_in"] == "2026-12-24T13:30:00Z"


def test_normalize_airlabs_flight_omits_missing_fields():
    flight = pf.normalize_airlabs_flight({"flight_iata": "AI101", "status": "scheduled"})
    assert flight == {"ident": "AI101", "status": "scheduled"}
    assert pf.normalize_airlabs_flight(None) is None


def test_fetch_flights_raises_on_airlabs_error_object():
    session = FakeSession(
        get_responses=[
            FakeResponse({"error": {"message": "Invalid API key", "code": 403}})
        ]
    )
    with pytest.raises(RuntimeError, match="Invalid API key"):
        pf.fetch_flights("AI101", "bad-key", session=session)


def make_airlabs_schedule(**overrides):
    raw = {
        "flight_iata": "6E656",
        "status": "scheduled",
        "dep_iata": "DEL",
        "arr_iata": "BOM",
        "dep_terminal": "1",
        "dep_gate": "A1",
        "arr_terminal": "2",
        "arr_gate": "B2",
        "dep_time_utc": "2026-12-23 10:00",
        "dep_estimated_utc": "2026-12-23 10:20",
        "arr_time_utc": "2026-12-23 12:15",
        "arr_estimated_utc": "2026-12-23 12:35",
        "reg_number": "VT-IND",
        "aircraft_icao": "A20N",
        "delayed": 20,
    }
    raw.update(overrides)
    return raw


def test_fetch_flights_handles_empty_or_null_response():
    session = FakeSession(
        get_responses=[
            FakeResponse({"response": None}),
            FakeResponse({"response": []}),
            FakeResponse({"response": []}),
            FakeResponse({"response": []}),
        ]
    )
    assert pf.fetch_flights("AI101", "key", session=session) == []
    assert pf.fetch_flights("AI101", "key", session=session) == []
    assert [url.split("?")[0] for url, _ in session.get_calls] == [
        "https://airlabs.co/api/v9/flight",
        "https://airlabs.co/api/v9/schedules",
        "https://airlabs.co/api/v9/flight",
        "https://airlabs.co/api/v9/schedules",
    ]


def test_fetch_flights_falls_back_to_schedules_and_maps_fields():
    session = FakeSession(
        get_responses=[
            FakeResponse({"response": None}),
            FakeResponse({"response": [make_airlabs_schedule()]}),
        ]
    )
    flights = pf.fetch_flights(
        "6E656", "secret-key", session=session, date="2026-12-23"
    )
    assert len(flights) == 1
    flight = flights[0]
    assert flight["ident"] == "6E656"
    assert flight["status"] == "scheduled"
    assert flight["origin"] == "DEL"
    assert flight["destination"] == "BOM"
    assert flight["terminal_origin"] == "1"
    assert flight["gate_origin"] == "A1"
    assert flight["terminal_destination"] == "2"
    assert flight["gate_destination"] == "B2"
    assert flight["scheduled_out"] == "2026-12-23T10:00:00Z"
    assert flight["estimated_out"] == "2026-12-23T10:20:00Z"
    assert flight["scheduled_in"] == "2026-12-23T12:15:00Z"
    assert flight["estimated_in"] == "2026-12-23T12:35:00Z"
    assert flight["registration"] == "VT-IND"
    assert flight["aircraft_icao"] == "A20N"
    assert flight["delayed"] == "20"

    assert [url for url, _ in session.get_calls] == [
        "https://airlabs.co/api/v9/flight?flight_iata=6E656&api_key=secret-key",
        "https://airlabs.co/api/v9/schedules?flight_iata=6E656&api_key=secret-key",
    ]


def test_fetch_flights_falls_back_to_schedules_on_404():
    session = FakeSession(
        get_responses=[
            FakeResponse({}, status_code=404),
            FakeResponse({"response": [make_airlabs_schedule()]}),
        ]
    )
    flights = pf.fetch_flights("6E656", "key", session=session)
    assert len(flights) == 1
    assert flights[0]["origin"] == "DEL"
    assert session.get_calls[1][0].startswith(
        "https://airlabs.co/api/v9/schedules?"
    )


def test_fetch_flights_schedules_prefers_matching_date_else_first():
    other_day = make_airlabs_schedule(
        dep_time_utc="2026-12-22 10:00",
        arr_time_utc="2026-12-22 12:15",
    )
    target_day = make_airlabs_schedule()
    session = FakeSession(
        get_responses=[
            FakeResponse({"response": None}),
            FakeResponse({"response": [other_day, target_day]}),
        ]
    )
    flights = pf.fetch_flights(
        "6E656", "key", session=session, date="2026-12-23"
    )
    assert flights[0]["scheduled_out"] == "2026-12-23T10:00:00Z"

    session2 = FakeSession(
        get_responses=[
            FakeResponse({"response": None}),
            FakeResponse({"response": [other_day, target_day]}),
        ]
    )
    flights2 = pf.fetch_flights(
        "6E656", "key", session=session2, date="2026-12-25"
    )
    assert flights2[0]["scheduled_out"] == "2026-12-22T10:00:00Z"


def test_run_poll_schedule_fallback_populates_full_state():
    session = FakeSession(
        get_responses=[
            FakeResponse({"response": None}),
            FakeResponse({"response": [make_airlabs_schedule()]}),
            FakeResponse({"ac": []}),
        ]
    )
    state = {}
    config = {"ident": "6E656", "date": "2026-12-23", "active": True}
    summary = pf.run_poll(
        [config], state, now=NOW, api_key="test-key", session=session
    )
    assert summary["polled"] == ["6E656"]
    assert summary["errors"] == []
    record = state["6E656:2026-12-23"]
    assert record["origin"] == "DEL"
    assert record["destination"] == "BOM"
    assert record["terminal_origin"] == "1"
    assert record["gate_origin"] == "A1"
    assert record["terminal_destination"] == "2"
    assert record["gate_destination"] == "B2"
    assert record["scheduled_out"] == "2026-12-23T10:00:00Z"
    assert record["scheduled_in"] == "2026-12-23T12:15:00Z"
    assert record["estimated_out"] == "2026-12-23T10:20:00Z"
    assert record["estimated_in"] == "2026-12-23T12:35:00Z"
    assert record["registration"] == "VT-IND"
    assert record["aircraft_icao"] == "A20N"
    assert record["delayed"] == "20"
    assert session.get_calls[1][0] == (
        "https://airlabs.co/api/v9/schedules?flight_iata=6E656&api_key=test-key"
    )


def test_select_flight_matches_date_and_returns_none_when_missing():
    old = make_flight(
        scheduled_out="2026-12-23T10:00:00Z",
        estimated_out="2026-12-23T10:00:00Z",
        scheduled_in="2026-12-23T13:00:00Z",
        estimated_in="2026-12-23T13:00:00Z",
    )
    target = make_flight()
    assert pf.select_flight([old, target], "2026-12-24") is target
    assert pf.select_flight([old], "2026-12-24") is None
    assert pf.select_flight([], "2026-12-24") is None
    assert pf.select_flight([old, target], None) is old


# ---------------------------------------------------------------------------
# adsb.lol enrichment and inbound aircraft detection
# ---------------------------------------------------------------------------


def test_fetch_adsb_aircraft_parses_ac0_without_api_key():
    session = FakeSession(
        get_responses=[
            FakeResponse(
                {
                    "ac": [
                        {
                            "alt_baro": 35000,
                            "gs": 452.5,
                            "flight": "AIC100 ",
                            "lat": 12.34,
                            "lon": 77.65,
                        }
                    ]
                }
            )
        ]
    )
    live = pf.fetch_adsb_aircraft("VT-ABC", session=session)
    assert live == {
        "registration": "VT-ABC",
        "airborne": True,
        "callsign": "AIC100",
        "altitude_ft": 35000,
        "ground_speed_kt": 452.5,
        "lat": 12.34,
        "lon": 77.65,
    }
    url, kwargs = session.get_calls[0]
    assert url == "https://api.adsb.lol/v2/reg/VT-ABC"
    assert kwargs["timeout"] <= pf.ADSB_LOL_TIMEOUT_SECONDS
    assert "api_key" not in url
    assert "api_key" not in str(kwargs.get("headers") or {})


def test_fetch_adsb_aircraft_marks_ground_aircraft_not_airborne():
    session = FakeSession(
        get_responses=[
            FakeResponse(
                {
                    "ac": [
                        {
                            "alt_baro": "ground",
                            "gs": 4,
                            "flight": "AIC100",
                            "lat": 12.34,
                            "lon": 77.65,
                        }
                    ]
                }
            )
        ]
    )
    live = pf.fetch_adsb_aircraft("VT-ABC", session=session)
    assert live["airborne"] is False
    assert live["callsign"] == "AIC100"


def test_fetch_adsb_aircraft_returns_none_on_404_or_network_error():
    session = FakeSession(get_responses=[FakeResponse({}, status_code=404)])
    assert pf.fetch_adsb_aircraft("VT-ABC", session=session) is None

    session2 = FakeSession(get_responses=[RuntimeError("network down")])
    assert pf.fetch_adsb_aircraft("VT-ABC", session=session2) is None


def test_fetch_adsb_aircraft_without_registration_makes_no_request():
    session = FakeSession()
    assert pf.fetch_adsb_aircraft(None, session=session) is None
    assert pf.fetch_adsb_aircraft("  ", session=session) is None
    assert session.get_calls == []


def test_fetch_adsb_aircraft_empty_ac_list_returns_none():
    session = FakeSession(get_responses=[FakeResponse({"ac": []})])
    assert pf.fetch_adsb_aircraft("VT-ABC", session=session) is None


def test_inbound_airborne_detects_scheduled_tail_on_other_callsign():
    baseline, alerts = pf.process_flight(
        CONFIG, make_flight(status="scheduled"), {}, NOW
    )
    assert alerts == []
    assert baseline["inbound_airborne"] is False
    assert baseline["adsb_live"] is None

    adsb = {
        "airborne": True,
        "callsign": "AIC100",
        "altitude_ft": 12000,
        "ground_speed_kt": 320,
    }
    record, alerts = pf.process_flight(
        CONFIG,
        make_flight(status="scheduled"),
        baseline,
        NOW + timedelta(minutes=10),
        adsb=adsb,
    )
    assert record["adsb_live"] == adsb
    assert record["inbound_airborne"] is True
    assert [alert.alert_type for alert in alerts] == ["inbound_airborne"]
    assert "VT-ABC" in alerts[0].body
    assert "AIC100" in alerts[0].body
    assert "12000 ft" in alerts[0].body
    assert "320 kt" in alerts[0].body


def test_inbound_airborne_ignores_same_callsign_ground_and_departed():
    baseline, _ = pf.process_flight(CONFIG, make_flight(status="scheduled"), {}, NOW)

    same_callsign = {
        "airborne": True,
        "callsign": "AI101",
        "altitude_ft": 5000,
        "ground_speed_kt": 200,
    }
    record, _ = pf.process_flight(
        CONFIG, make_flight(status="scheduled"), baseline, NOW, adsb=same_callsign
    )
    assert record["inbound_airborne"] is False

    on_ground = {
        "airborne": False,
        "callsign": "AIC100",
        "altitude_ft": None,
        "ground_speed_kt": 5,
    }
    record, _ = pf.process_flight(
        CONFIG, make_flight(status="scheduled"), baseline, NOW, adsb=on_ground
    )
    assert record["inbound_airborne"] is False

    departed = {
        "airborne": True,
        "callsign": "AIC100",
        "altitude_ft": 15000,
        "ground_speed_kt": 380,
    }
    record, _ = pf.process_flight(
        CONFIG, make_flight(status="en-route"), baseline, NOW, adsb=departed
    )
    assert record["inbound_airborne"] is False
    assert record["adsb_live"] == departed


def test_inbound_airborne_info_is_included_in_other_alerts():
    baseline, _ = pf.process_flight(CONFIG, make_flight(status="scheduled"), {}, NOW)
    adsb = {
        "airborne": True,
        "callsign": "AIC100",
        "altitude_ft": 12000,
        "ground_speed_kt": 320,
    }
    record, alerts = pf.process_flight(
        CONFIG,
        make_flight(status="scheduled", gate_origin="B2"),
        baseline,
        NOW + timedelta(minutes=10),
        adsb=adsb,
    )
    by_type = {alert.alert_type: alert for alert in alerts}
    assert set(by_type) == {"gate_change", "inbound_airborne"}
    assert "Inbound aircraft (VT-ABC) is airborne" in by_type["gate_change"].body
    assert "callsign AIC100" in by_type["gate_change"].body
    assert record["inbound_airborne"] is True

    # Already flagged inbound airborne: new alerts still include inbound context,
    # but no duplicate inbound_airborne alert.
    record2, alerts2 = pf.process_flight(
        CONFIG,
        make_flight(status="scheduled", gate_origin="C3"),
        record,
        NOW + timedelta(minutes=20),
        adsb=adsb,
    )
    assert [alert.alert_type for alert in alerts2] == ["gate_change"]
    assert "Inbound aircraft (VT-ABC) is airborne" in alerts2[0].body


# ---------------------------------------------------------------------------
# Poll cycle integration
# ---------------------------------------------------------------------------


def test_run_poll_first_run_baseline_and_no_alert():
    session = FakeSession(get_responses=poll_responses())
    delivered = []
    state = {}
    summary = pf.run_poll(
        [CONFIG],
        state,
        now=NOW,
        api_key="test-key",
        session=session,
        on_alert=lambda alert, record: delivered.append((alert, record)),
    )
    assert summary["polled"] == ["AI101"]
    assert summary["errors"] == []
    assert delivered == []
    assert STATE_KEY in state
    assert state[STATE_KEY]["initialized"] is True
    assert state[STATE_KEY]["registration"] == "VT-ABC"
    assert state[STATE_KEY]["origin"] == "DEL"
    assert state[STATE_KEY]["destination"] == "BOM"
    assert state[STATE_KEY]["adsb_live"] is None
    assert state[STATE_KEY]["inbound_airborne"] is False
    assert state[STATE_KEY]["last_polled_at"] == iso(NOW)
    assert [url for url, _ in session.get_calls] == [
        "https://airlabs.co/api/v9/flight?flight_iata=AI101&api_key=test-key",
        "https://api.adsb.lol/v2/reg/VT-ABC",
    ]


def test_run_poll_enriches_with_adsb_lol_and_flags_inbound_airborne():
    flight = make_flight(status="scheduled")
    adsb_payload = {
        "ac": [
            {
                "alt_baro": 8000,
                "gs": 250,
                "flight": "AIC100",
                "lat": 10.5,
                "lon": 76.2,
            }
        ]
    }
    session = FakeSession(
        get_responses=[
            FakeResponse({"response": to_airlabs(flight)}),
            FakeResponse(adsb_payload),
        ]
    )
    state = {}
    summary = pf.run_poll(
        [CONFIG], state, now=NOW, api_key="test-key", session=session
    )
    assert summary["polled"] == ["AI101"]
    assert summary["errors"] == []
    record = state[STATE_KEY]
    assert record["adsb_live"] == {
        "airborne": True,
        "callsign": "AIC100",
        "altitude_ft": 8000,
        "ground_speed_kt": 250,
    }
    assert record["inbound_airborne"] is True
    assert session.get_calls[1][0] == "https://api.adsb.lol/v2/reg/VT-ABC"


def test_run_poll_tolerates_adsb_lol_failure():
    session = FakeSession(
        get_responses=[
            FakeResponse({"response": to_airlabs(make_flight())}),
            RuntimeError("adsb.lol down"),
        ]
    )
    state = {}
    summary = pf.run_poll(
        [CONFIG], state, now=NOW, api_key="test-key", session=session
    )
    assert summary["polled"] == ["AI101"]
    assert summary["errors"] == []
    assert state[STATE_KEY]["adsb_live"] is None
    assert state[STATE_KEY]["inbound_airborne"] is False


def test_run_poll_skips_expensive_flight_without_http():
    session = FakeSession()
    state = {
        STATE_KEY: {
            "ident": "AI101",
            "initialized": True,
            "scheduled_out": iso(NOW + timedelta(hours=48)),
            "last_polled_at": iso(NOW - timedelta(hours=1)),
        }
    }
    summary = pf.run_poll(
        [CONFIG], state, now=NOW, api_key="test-key", session=session
    )
    assert summary["polled"] == []
    assert summary["skipped"] == ["AI101"]
    assert session.get_calls == []


def test_run_poll_sends_alerts_on_meaningful_change():
    poll_now = datetime(2026, 12, 24, 0, 0, 0, tzinfo=timezone.utc)
    baseline_flight = make_flight(
        scheduled_out=iso(poll_now + timedelta(hours=10)),
        estimated_out=iso(poll_now + timedelta(hours=10)),
        estimated_in=iso(poll_now + timedelta(hours=13)),
        scheduled_in=iso(poll_now + timedelta(hours=13)),
    )
    baseline, _ = pf.process_flight(CONFIG, baseline_flight, {}, poll_now)
    baseline["last_polled_at"] = iso(poll_now - timedelta(minutes=31))
    state = {STATE_KEY: baseline}

    changed = dict(baseline_flight, status="Delayed", gate_origin="B9")
    session = FakeSession(get_responses=poll_responses(changed))
    delivered = []
    summary = pf.run_poll(
        [CONFIG],
        state,
        now=poll_now,
        api_key="test-key",
        session=session,
        on_alert=lambda alert, record: delivered.append((alert, record)),
    )

    assert summary["polled"] == ["AI101"]
    assert summary["errors"] == []
    assert len(summary["alerts"]) == 2
    assert {alert.alert_type for alert, _ in delivered} == {
        "status_change",
        "gate_change",
    }
    for alert, record in delivered:
        assert alert.ident == "AI101"
        assert record["status"] == "Delayed"
        assert record["gate_origin"] == "B9"
    assert state[STATE_KEY]["status"] == "Delayed"


def test_run_poll_skips_inactive_flights_and_continues_after_fetch_error():
    configs = [
        {"ident": "OFF1", "date": "2026-12-24", "active": False},
        CONFIG,
    ]
    session = FakeSession(
        get_responses=[
            FakeResponse({"error": "something"}, status_code=500),
        ]
    )
    state = {}
    summary = pf.run_poll(
        configs, state, now=NOW, api_key="test-key", session=session
    )
    assert summary["skipped"] == ["OFF1"]
    assert summary["errors"] and summary["errors"][0].startswith("AI101")
    assert state == {}
    assert len(session.get_calls) == 1


def test_run_poll_alerts_are_isolated_from_delivery_failure():
    poll_now = datetime(2026, 12, 24, 0, 0, 0, tzinfo=timezone.utc)
    baseline_flight = make_flight(
        scheduled_out=iso(poll_now + timedelta(hours=10)),
        estimated_out=iso(poll_now + timedelta(hours=10)),
        estimated_in=iso(poll_now + timedelta(hours=13)),
        scheduled_in=iso(poll_now + timedelta(hours=13)),
    )
    baseline, _ = pf.process_flight(CONFIG, baseline_flight, {}, poll_now)
    baseline["last_polled_at"] = iso(poll_now - timedelta(minutes=31))
    state = {STATE_KEY: baseline}
    changed = dict(baseline_flight, status="Delayed")
    session = FakeSession(get_responses=poll_responses(changed))

    def failing_sender(alert, record):
        raise RuntimeError("FCM down")

    summary = pf.run_poll(
        [CONFIG],
        state,
        now=poll_now,
        api_key="test-key",
        session=session,
        on_alert=failing_sender,
    )
    assert summary["polled"] == ["AI101"]
    assert len(summary["alerts"]) == 1
    assert summary["errors"] == ["AI101: alert delivery failed: FCM down"]
    assert state[STATE_KEY]["status"] == "Delayed"


def test_run_poll_no_matching_date_updates_last_polled_only():
    session = FakeSession(
        get_responses=[FakeResponse({"response": to_airlabs(make_flight())})]
    )
    state = {}
    config = {"ident": "AI101", "date": "2026-12-25", "active": True}
    summary = pf.run_poll(
        [config], state, now=NOW, api_key="test-key", session=session
    )
    assert summary["polled"] == []
    assert summary["skipped"] == ["AI101"]
    assert len(session.get_calls) == 1
    record = state["AI101:2026-12-25"]
    assert record["last_polled_at"] == iso(NOW)
    assert "initialized" not in record


def test_save_state_file_only_reports_changes(tmp_path):
    path = tmp_path / "state.json"
    state = {"AI101:2026-12-24": {"status": "Scheduled"}}
    assert pf.save_state_file(path, state) is True
    assert json.loads(path.read_text(encoding="utf-8")) == state
    assert pf.save_state_file(path, state) is False
    state["AI101:2026-12-24"]["status"] = "Delayed"
    assert pf.save_state_file(path, state) is True
    assert json.loads(path.read_text(encoding="utf-8"))["AI101:2026-12-24"][
        "status"
    ] == "Delayed"
