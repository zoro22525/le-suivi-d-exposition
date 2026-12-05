from datetime import date, timedelta, timezone
from hashlib import sha256
import json
from pathlib import Path
import re
import unicodedata
from urllib.parse import urlsplit

from .portal import DATASETS, SourceError


KST = timezone(timedelta(hours=9))
HISTORY_DAYS = 540
VERIFIED = Path(__file__).with_name("verified-events.json")
CATEGORY_PATTERNS = {
    "robotics": r"로봇|robot|로보틱스|로보월드|로보컵|로보페스트|로보콘|로보레이브",
    "creative": r"자유\s*창작|창작\s*(전시|대회|경진|축제|페어)|아이디어\s*(대회|공모|경진)|일러스트레이션\s*페어|일러스타|동인\s*(행사|전시)",
    "invention": r"발명|invention",
    "engineering": r"공학|engineering|임베디드|모빌리티|과학\s*기술|과학\s*(발명|경진)|항공\s*우주|메카트로닉스",
    "maker": r"메이커\s*(?=페어|페스타|축제|대회|톤|경진|스페이스)|maker\s*faire|메이킹\s*(축제|대회|페어)|디지털\s*제작",
    "printing3d": r"3\s*d\s*프린[팅터트]|3\s*d\s*print|쓰리디\s*프린|적층\s*제조|additive\s*manufacturing",
    "cosplay": r"코스프레|코스튬\s*플레이|cosplay|일러스타|코믹\s*월드|코스앤코믹",
    "animation": r"애니메이션|animation|애니메|anime|코믹\s*월드|동인\s*(행사|전시)|일러스타",
}
RULES = {name: re.compile(pattern, re.I) for name, pattern in CATEGORY_PATTERNS.items()}
TOPICAL_EVENT = re.compile(r"대회|경진|경연|공모|페어|전시|페스티벌|박람회|콘테스트|엑스포|축제|festival|expo|contest|championship|fair|convention", re.I)
UNRELATED = re.compile(r"합창|재즈|클래식|뮤지컬|오페라|콘서트|[\s;]음악|발레|응원제|보물찾기|마라톤|영화\s*상영", re.I)
REGIONS = {
    "서울": "서울특별시", "부산": "부산광역시", "대구": "대구광역시", "인천": "인천광역시",
    "광주광역시": "광주광역시", "대전": "대전광역시", "울산": "울산광역시", "세종": "세종특별자치시",
    "경기": "경기도", "강원": "강원특별자치도", "충북": "충청북도", "충청북": "충청북도",
    "충남": "충청남도", "충청남": "충청남도", "전북": "전북특별자치도", "전라북": "전북특별자치도",
    "전남": "전라남도", "전라남": "전라남도", "경북": "경상북도", "경상북": "경상북도",
    "경남": "경상남도", "경상남": "경상남도", "제주": "제주특별자치도",
}


def text(value):
    if not isinstance(value, str):
        return None
    cleaned = " ".join(value.split())
    return cleaned if cleaned.lower() not in {"", "-", "null", "미정", "해당없음", "해당 없음", "없음"} else None


def website(value):
    value = text(value)
    if not value or any(character.isspace() for character in value):
        return None
    if value.startswith("www."):
        value = f"https://{value}"
    try:
        parsed = urlsplit(value)
        if parsed.scheme in {"https", "http"} and parsed.hostname and not parsed.username and not parsed.password:
            return value
    except ValueError:
        return None
    return None


def iso_date(value):
    value = text(value)
    if value is None or re.fullmatch(r"\d{4}-\d{2}-\d{2}", value) is None:
        return None
    try:
        return date.fromisoformat(value).isoformat()
    except ValueError:
        return None


def category_ids(title, description=None):
    if UNRELATED.search(title):
        return []
    direct = [name for name, pattern in RULES.items() if pattern.search(title)]
    if not TOPICAL_EVENT.search(title) and not any(name in direct for name in ("cosplay", "animation", "maker")):
        return []
    if direct or not description:
        return direct
    # Generic events count only when the title itself is science or creative themed.
    if re.search(r"과학|창작|청소년|만화", title):
        return [name for name, pattern in RULES.items() if pattern.search(description)]
    return []


def region_name(*values):
    for value in values:
        if not value:
            continue
        for prefix, region in REGIONS.items():
            if value.startswith(prefix):
                return region
    return None


def coordinates(latitude, longitude):
    try:
        lat, lon = float(latitude), float(longitude)
    except (ValueError, TypeError):
        return None, None
    if not (32.9 <= lat <= 39 and 124.5 <= lon <= 132):
        return None, None
    return round(lat, 6), round(lon, 6)


def canonical(value):
    return "".join(character for character in unicodedata.normalize("NFKC", value or "").casefold()
                   if character.isalnum())


def identity(event):
    title = canonical(event["title"])
    start = event.get("startDate") or event.get("endDate") or ""
    if start and len(title) > 4:
        # Titles often put the edition year in different places.
        title = title.removeprefix(start[:4]).removesuffix(start[:4]) or title
    return title, start, event.get("region") or canonical(event.get("venue"))


def normalize_row(row, dataset):
    prefix = dataset.prefix
    title = text(row.get(f"{prefix}_NM"))
    description = text(row.get(f"{prefix}_CO"))
    if not title or not (categories := category_ids(title, description)):
        return None
    start = iso_date(row.get(f"{prefix}_START_DATE"))
    end = iso_date(row.get(f"{prefix}_END_DATE"))
    if not (start or end) or (start and end and end < start):
        return None

    address = text(row.get("RDNMADR")) or text(row.get("LNMADR"))
    place = text(row.get("OPAR"))
    venue = " · ".join(filter(None, (place, address))) or None
    region = region_name(address, place)
    lat, lon = coordinates(row.get("LATITUDE"), row.get("LONGITUDE"))
    url = website(row.get("HOMEPAGE_URL"))
    fee = text(row.get("ADMFEE")) or text(row.get("CHRGE_INFO"))
    age = text(row.get("ENTNC_AGE"))
    organizations = [f"{label} {value}" for label, key in (
        ("주최", "AUSPC_INSTT_NM"), ("주관", "MNNST_NM"), ("후원", "SUPRT_INSTT_NM"),
    ) if (value := text(row.get(key)))]
    event = {
        "title": title,
        "description": description,
        "categories": categories,
        "officialSiteName": urlsplit(url).hostname if url else None,
        "officialUrl": url,
        "venue": venue,
        "region": region,
        "latitude": lat,
        "longitude": lon,
        "startDate": start,
        "endDate": end,
        "fee": f"관람료 {fee}" if fee else None,
        "eligibility": f"관람 연령 {age}" if age else None,
        "organizers": " / ".join(organizations) or None,
        "sources": [{"name": dataset.name, "url": dataset.url}],
    }
    event["id"] = f"portal-{sha256('|'.join(identity(event)).encode()).hexdigest()[:24]}"
    return event


def load_verified_events(path=VERIFIED):
    events = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(events, list):
        raise SourceError("검토한 행사 목록이 배열 형식이 아닙니다")
    ids = set()
    for event in events:
        if (not isinstance(event, dict) or not text(event.get("id")) or event["id"] in ids or
                not text(event.get("title")) or not event.get("categories") or
                any(category not in RULES for category in event["categories"]) or
                any(value is not None and iso_date(value) is None for key, value in event.items()
                    if key in {"startDate", "endDate", "applicationStart", "applicationEnd"}) or
                not event.get("sources") or any(not text(source.get("name")) or not website(source.get("url"))
                                                for source in event["sources"])):
            raise SourceError("검토한 행사에 잘못된 값 또는 중복 ID가 있습니다")
        ids.add(event["id"])
    return events


def deduplicate(events, today):
    minimum = (today - timedelta(days=HISTORY_DAYS)).isoformat()
    combined = {}
    for event in events:
        end = event.get("endDate") or event.get("startDate")
        if end and end < minimum:
            continue
        key = identity(event)
        if not key[1]:
            key = (*key, event["id"])
        if key not in combined:
            combined[key] = event.copy()
            continue
        merged = combined[key]
        original_venue = canonical(merged.get("venue"))
        locations_agree = not original_venue or original_venue == canonical(event.get("venue"))
        for field, value in event.items():
            if field in {"latitude", "longitude"} and not locations_agree:
                continue
            if merged.get(field) is None:
                merged[field] = value
        merged["categories"] = list(dict.fromkeys(merged["categories"] + event["categories"]))
        merged["sources"] = list({source["url"]: source for source in merged["sources"] + event["sources"]}.values())
    return sorted(combined.values(), key=lambda event: (event.get("startDate") or "", event["id"]), reverse=True)


def collect(portal, verified, today):
    events = list(verified)
    matched = 0
    for dataset in DATASETS:
        rows = portal.rows(dataset)
        relevant = [event for row in rows if (event := normalize_row(row, dataset)) is not None]
        matched += len(relevant)
        print(f"{dataset.name}: {len(rows)}개 원본 중 관련 {len(relevant)}개")
        events.extend(sorted(relevant, key=lambda event: -sum(field is not None for field in event.values())))
    if not matched:
        raise SourceError("두 공식 데이터의 전체 원본에서 대상 행사를 찾지 못했습니다")
    result = deduplicate(events, today)
    if not result:
        raise SourceError("배포할 행사 목록이 비었습니다")
    return result
