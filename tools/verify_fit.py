"""Independently decode a ride with fitdecode and require valid FIT CRCs.

pip install -r tools/requirements-dev.txt
python tools/verify_fit.py path/to/ride.fit
"""
import argparse
import json
from pathlib import Path
import sys

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("files", type=Path, nargs="+")
parser.add_argument("--modules", type=Path, help="Optional installed Python module directory")
args = parser.parse_args()
if args.modules:
    sys.path.insert(0, str(args.modules.resolve()))
import fitdecode

for path in args.files:
    messages = {}
    with fitdecode.FitReader(path, check_crc=fitdecode.CrcCheck.RAISE,
                             error_handling=fitdecode.ErrorHandling.RAISE) as reader:
        for frame in reader:
            if isinstance(frame, fitdecode.FitDataMessage):
                messages.setdefault(frame.name, []).append(
                    {field.name: field.value for field in frame.fields})
    for required in ("file_id", "record", "event", "lap", "session", "activity"):
        assert messages.get(required), f"Missing {required}: {path}"
    records = messages["record"]
    session = messages["session"][-1]
    assert session["sport"] == "cycling"
    assert session["sub_sport"] == "indoor_cycling"
    assert session["total_timer_time"] <= session["total_elapsed_time"]
    assert messages["activity"][-1]["total_timer_time"] == session["total_timer_time"]
    assert messages["lap"][-1]["total_timer_time"] == session["total_timer_time"]
    if path.name == "paused-heart.fit":
        assert len(records) == 2
        assert [r["heart_rate"] for r in records] == [120, 130]
        assert [r["cadence"] for r in records] == [60, 70]
        assert [r["power"] for r in records] == [100, 150]
        assert session["total_timer_time"] == 4.0
        assert session["total_elapsed_time"] == 14.0
        assert [e["event_type"] for e in messages["event"]] == ["start", "stop", "start", "stop"]
    elif path.name == "interrupted.fit":
        assert len(records) == 2
        assert records[0]["cadence"] == records[0]["power"] == 0
        assert all(r["heart_rate"] is None for r in records)
        assert records[1]["cadence"] is None and records[1]["power"] is None
    result = {"file": path.name, "crc_verified": True, "record_count": len(records),
              "nonzero_cadence_records": sum((r.get("cadence") or 0) > 0 for r in records),
              "max_cadence_rpm": max((r.get("cadence") or 0) for r in records),
              "max_power_w": max((r.get("power") or 0) for r in records),
              "heart_records": sum(r.get("heart_rate") is not None for r in records),
              "session": session, "messages": messages}
    output = path.with_name(path.stem + "-decoded.json")
    output.write_text(json.dumps(result, ensure_ascii=False, indent=2, default=str), encoding="utf-8")
    print(json.dumps({k: v for k, v in result.items() if k != "messages"}, ensure_ascii=False, default=str))
