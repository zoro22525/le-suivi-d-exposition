import argparse
from datetime import datetime
import json
import os
from pathlib import Path
import sys
import tempfile

from .catalog import KST, collect, load_verified_events
from .portal import Portal, SourceError


def publish(path, events, now):
    """Keep the published file intact on failures and avoid identical commits."""
    generated = now.isoformat(timespec="seconds")
    if path.exists():
        try:
            previous = json.loads(path.read_text(encoding="utf-8"))
            stamp = datetime.fromisoformat(previous.get("generatedAt", ""))
            if previous.get("schemaVersion") == 1 and stamp.utcoffset() is not None:
                previous_events = {event["id"]: event for event in previous["events"]}
                if all(isinstance(event, dict) for event in previous_events.values()):
                    events = [carry_discovery(event, previous_events, generated) for event in events]
                if previous.get("events") == events:
                    return False
        except (AttributeError, KeyError, UnicodeError, ValueError, TypeError):
            pass
    path.parent.mkdir(parents=True, exist_ok=True)
    payload = {"schemaVersion": 1, "generatedAt": generated, "events": events}
    temp_path = None
    try:
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", newline="\n", delete=False,
                                         dir=path.parent, prefix=f".{path.name}.") as output:
            temp_path = Path(output.name)
            json.dump(payload, output, ensure_ascii=False, indent=2, allow_nan=False)
            output.write("\n")
        os.replace(temp_path, path)
    finally:
        if temp_path is not None:
            temp_path.unlink(missing_ok=True)
    return True


def carry_discovery(event, previous_events, generated):
    existing = previous_events.get(event["id"])
    first_seen = existing.get("firstSeenAt") if existing is not None else generated
    return {**event, "firstSeenAt": first_seen} if first_seen else event


def main(argv=None):
    parser = argparse.ArgumentParser(description="공식 행사 자료를 검색용 JSON으로 정리합니다.")
    parser.add_argument("--output", type=Path, default=Path("docs/events.json"))
    args = parser.parse_args(argv)
    now = datetime.now(KST)
    try:
        events = collect(Portal(), load_verified_events(), now.date())
        changed = publish(args.output, events, now)
    except (OSError, SourceError, ValueError) as error:
        print(f"수집 실패: {error}. 기존 배포 파일을 유지합니다.", file=sys.stderr)
        return 1
    print(f"행사 {len(events)}건 · {'갱신 완료' if changed else '내용 변경 없음'} · {args.output}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
