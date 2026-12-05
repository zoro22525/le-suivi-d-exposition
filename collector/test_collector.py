import contextlib
from datetime import date, datetime, timedelta
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, urlsplit

from collector.__main__ import main, publish
from collector.catalog import KST, collect, deduplicate, load_verified_events, normalize_row
from collector.portal import DATASETS, Portal, SourceError


TODAY = date(2026, 12, 6)
NOW = datetime(2026, 12, 6, 12, tzinfo=KST)
PERFORMANCE, FESTIVAL = DATASETS


def sample_row(prefix="EVENT", **fields):
    return {
        f"{prefix}_NM": "2027 과학 발명대회",
        f"{prefix}_START_DATE": "2027-01-09",
        f"{prefix}_END_DATE": "2027-01-09",
        "OPAR": "시민회관",
        "RDNMADR": "경기도 수원시",
        "LATITUDE": "37.2",
        "LONGITUDE": "127.0",
        **fields,
    }


class CollectorTests(unittest.TestCase):
    def test_relevant_event_keeps_known_facts_and_source(self):
        event = normalize_row(sample_row(ENTNC_AGE="전 연령", CHRGE_INFO="무료"), PERFORMANCE)
        self.assertEqual(event["region"], "경기도")
        self.assertEqual(event["latitude"], 37.2)
        self.assertIn("invention", event["categories"])
        self.assertEqual(event["sources"][0]["url"], PERFORMANCE.url)
        self.assertEqual(event["fee"], "관람료 무료")
        self.assertNotIn("applicationEnd", event)
        self.assertNotIn("highSchoolEligible", event)

    def test_filters_unrelated_concert_and_invalid_date(self):
        self.assertIsNone(normalize_row(sample_row(EVENT_NM="애니메이션 오케스트라 콘서트"), PERFORMANCE))
        self.assertIsNone(normalize_row(sample_row(EVENT_END_DATE="2026-01-09"), PERFORMANCE))

    def test_merges_provenance_and_keeps_different_region_separate(self):
        performance = normalize_row(sample_row(), PERFORMANCE)
        festival = normalize_row(sample_row("FSTVL", FSTVL_NM="과학발명 대회 2027"), FESTIVAL)
        other_city = normalize_row(sample_row("FSTVL", RDNMADR="부산광역시 수영구"), FESTIVAL)
        events = deduplicate([performance, festival, other_city], TODAY)
        self.assertEqual(len(events), 2)
        winner = next(event for event in events if event["region"] == "경기도")
        self.assertEqual(winner["id"], performance["id"])
        self.assertEqual({source["url"] for source in winner["sources"]}, {PERFORMANCE.url, FESTIVAL.url})

    def test_packaged_verified_rows(self):
        events = load_verified_events()
        self.assertGreaterEqual(len(events), 3)
        self.assertTrue(any(event.get("highSchoolEligible") for event in events))
        self.assertTrue(any(event.get("clubEligible") for event in events))

    def test_fetch_uses_robots_and_download_shape(self):
        calls = []
        row = sample_row()

        def get(url, accept):
            parsed = urlsplit(url)
            query = parse_qs(parsed.query)
            calls.append((parsed.path, query))
            if parsed.path == "/robots.txt":
                return b"User-agent: *\nAllow: /download/\n"
            if parsed.path == "/download/columList.json":
                metadata = {"totalCount": 3, "tableVO": {"colNmList": list(row), "svcTableNm": "tn_pubr_public_example"}}
                return json.dumps(metadata).encode()
            return json.dumps([row] * (2 if query["page"] == ["1"] else 1)).encode()

        with patch("collector.portal.PER_PAGE", 2):
            self.assertEqual(len(Portal(get=get).rows(PERFORMANCE)), 3)
        self.assertEqual(len(calls), 4)
        self.assertEqual(calls[2][1]["colNmList"], list(row))

    def test_refuses_when_robots_disallows_download(self):
        portal = Portal(get=lambda url, accept: b"User-agent: *\nDisallow: /download/\n")
        with self.assertRaisesRegex(SourceError, "robots.txt"):
            portal.rows(PERFORMANCE)

    def test_source_failure_does_not_overwrite_published_file(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "events.json"
            output.write_bytes(b"last known payload")
            with patch("collector.__main__.collect", side_effect=SourceError("test error")):
                with contextlib.redirect_stderr(io.StringIO()):
                    self.assertEqual(main(["--output", str(output)]), 1)
            self.assertEqual(output.read_bytes(), b"last known payload")

    def test_rejects_entirely_unrecognized_sources(self):
        class EmptyPortal:
            def rows(self, dataset):
                return [sample_row(dataset.prefix, **{f"{dataset.prefix}_NM": "요리 행사"})]

        with contextlib.redirect_stdout(io.StringIO()):
            with self.assertRaises(SourceError):
                collect(EmptyPortal(), load_verified_events(), TODAY)

    def test_identical_catalog_keeps_timestamp_and_discovery_dates(self):
        event = normalize_row(sample_row(), PERFORMANCE)
        another_event = normalize_row(sample_row(EVENT_NM="2027 로봇대회"), PERFORMANCE)
        tomorrow = NOW + timedelta(days=1)
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "events.json"
            self.assertTrue(publish(output, [event], NOW))
            self.assertFalse(publish(output, [event], tomorrow))
            self.assertTrue(publish(output, [event, another_event], tomorrow))
            self.assertFalse(publish(output, [event, another_event], tomorrow + timedelta(days=1)))
            known, new = json.loads(output.read_text(encoding="utf-8"))["events"]
            self.assertNotIn("firstSeenAt", known)
            self.assertEqual(new["firstSeenAt"], tomorrow.isoformat())


if __name__ == "__main__":
    unittest.main()
