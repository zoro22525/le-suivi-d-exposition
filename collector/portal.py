from dataclasses import dataclass
from http.client import HTTPException
import json
from time import sleep
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen
from urllib.robotparser import RobotFileParser


ORIGIN = "https://www.data.go.kr"
USER_AGENT = "LeSuiviExposition/1.0 (Korean public event catalog)"
PER_PAGE = 5_000
MAX_ROWS = 50_000  # The portal's limit for downloads of grid data.
MAX_RESPONSE_BYTES = 12 * 1024 * 1024


class SourceError(ValueError):
    """An upstream response cannot safely replace the last good catalog."""


@dataclass(frozen=True)
class Dataset:
    id: str
    name: str
    prefix: str

    @property
    def url(self):
        return f"{ORIGIN}/data/{self.id}/standard.do"


DATASETS = (
    Dataset("15013106", "공공데이터포털 · 전국공연행사정보표준데이터", "EVENT"),
    Dataset("15013104", "공공데이터포털 · 전국문화축제표준데이터", "FSTVL"),
)


def fetch(url, accept):
    for attempt in range(3):
        try:
            request = Request(url, headers={"User-Agent": USER_AGENT, "Accept": accept})
            with urlopen(request, timeout=35) as response:
                if urlsplit(response.url).netloc != urlsplit(ORIGIN).netloc:
                    raise SourceError("공개 다운로드 주소가 다른 호스트로 변경되었습니다")
                payload = response.read(MAX_RESPONSE_BYTES + 1)
                if len(payload) > MAX_RESPONSE_BYTES:
                    raise SourceError("원본 응답이 예상보다 큽니다")
                return payload
        except HTTPError as error:
            if 400 <= error.code < 500 and error.code not in {408, 429}:
                raise SourceError(f"공공데이터포털 응답 HTTP {error.code}") from error
            if attempt == 2:
                raise SourceError(f"공공데이터포털 응답 HTTP {error.code}") from error
        except (HTTPException, OSError) as error:
            if attempt == 2:
                raise SourceError(f"공공데이터포털 연결 실패 ({type(error).__name__})") from error
        sleep(2 ** (attempt + 1))


class Portal:
    def __init__(self, get=fetch):
        self.get = get
        self.robots = None

    def read_json(self, path, **parameters):
        url = f"{ORIGIN}{path}?{urlencode(parameters, doseq=True)}"
        if self.robots is None:
            robots = RobotFileParser()
            robots.parse(self.get(f"{ORIGIN}/robots.txt", "text/plain").decode("utf-8").splitlines())
            self.robots = robots
        if not self.robots.can_fetch(USER_AGENT, url):
            raise SourceError(f"robots.txt에서 다운로드를 허용하지 않습니다 ({path})")
        try:
            return json.loads(self.get(url, "application/json"))
        except (ValueError, UnicodeError) as error:
            raise SourceError(f"공개 다운로드의 JSON 응답을 읽을 수 없습니다 ({path})") from error

    def rows(self, dataset):
        try:
            meta = self.read_json("/download/columList.json", pk=dataset.id, ext="JSON")
            total = meta["totalCount"]
            table = meta["tableVO"]
            columns = table["colNmList"]
            table_name = table["svcTableNm"]
            required_columns = {f"{dataset.prefix}_NM", f"{dataset.prefix}_START_DATE", "OPAR"}
            if (type(total) is not int or not 0 < total <= MAX_ROWS or
                    not isinstance(columns, list) or not required_columns.issubset(columns) or
                    not isinstance(table_name, str) or not table_name.startswith("tn_pubr_public_")):
                raise SourceError("공개 다운로드의 건수 또는 열 구성이 변경되었습니다")
            rows = []
            for page in range(1, (total + PER_PAGE - 1) // PER_PAGE + 1):
                batch = self.read_json(
                    "/download/standard.json", publicDataPk=dataset.id, colNmList=columns,
                    totalCount=total, svcTableNm=table_name, perPage=PER_PAGE, page=page,
                )
                expected_count = min(total - len(rows), PER_PAGE)
                if (not isinstance(batch, list) or len(batch) != expected_count or
                        any(not isinstance(row, dict) or not required_columns.issubset(row) for row in batch)):
                    raise SourceError(f"공개 다운로드의 {page}번째 페이지가 불완전합니다")
                rows.extend(batch)
            return rows
        except (KeyError, TypeError, SourceError) as error:
            raise SourceError(f"{dataset.name} ({dataset.id}): {error}") from error
