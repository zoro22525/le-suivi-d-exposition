# le suivi d’exposition

한국의 로봇, 자유 창작, 발명, 공학, 메이커, 3D 프린팅, 코스프레, 애니메이션 행사 탐색기입니다. Android 8.0 이상에서 동작합니다. Kotlin·Jetpack Compose 앱, Python 수집기, GitHub Actions 및 Pages 구성 파일을 포함합니다.

## 휴대전화에 설치하기

1. 전달받은 `le-suivi-d-exposition-1.0.1.apk`를 휴대전화에 옮기고 파일을 엽니다. 1.0.0을 설치했다면 같은 앱에 업데이트할 수 있습니다.
2. 휴대전화가 요청하면 APK를 연 앱에 **이 출처 허용**을 켠 뒤 설치합니다. 설정 이름은 기종마다 다를 수 있습니다.
3. 앱을 한 번 열고 **설정 → 알림 → Android 알림 허용**을 누릅니다. 내장 행사 목록은 설치 직후에도 열 수 있습니다.
4. 17시 정각에 받으려면 **설정 → 알림 → 정확한 오후 5시 알림 허용**을 눌러 Android의 **알람 및 리마인더** 권한을 켭니다. 권한을 부여하면 Android가 정각 알람을 예약하며, 권한이 없으면 WorkManager가 17시를 목표로 알림을 처리합니다. 실행 시각은 배터리 정책과 기기 상태에 따라 달라질 수 있습니다. 토요일 17시에는 일일 알림과 다음 7일의 행사 요약이 각각 표시됩니다. 시스템 설정에서 앱을 **강제 종료**했다면 앱을 다시 엽니다. [Android 백그라운드 작업](https://developer.android.com/develop/background-work/background-tasks/persistent) · [정확한 알람](https://developer.android.com/develop/background-work/services/alarms)

## 자동 갱신을 무료로 켜기

1.0.1의 기본 피드는 [행사 데이터 주소](https://zoro22525.github.io/le-suivi-d-exposition/events.json)입니다. 앱에서 별도 주소를 저장한 적이 없다면 기본 피드를 사용합니다. 다른 GitHub 계정에서 직접 운영하려면 아래 순서로 배포하고 앱에 새 주소를 저장하세요.

GitHub 계정으로 로그인할 수 있어야 합니다. GitHub Free에서 공개 저장소와 표준 GitHub 호스팅 실행기를 사용합니다. APK와 서명 키는 저장소에 올릴 필요가 없습니다. [GitHub Pages 요금 및 공개 범위](https://docs.github.com/en/pages/getting-started-with-github-pages/what-is-github-pages) · [GitHub Actions 요금](https://docs.github.com/en/billing/concepts/product-billing/github-actions)

1. 프로젝트 ZIP을 풀고 `settings.gradle.kts`가 보이는 폴더를 엽니다. `.github` 폴더도 같은 위치에 있어야 합니다.
2. [GitHub Desktop](https://desktop.github.com/)에서 로그인합니다. **File → Add Local Repository**에서 위 폴더를 선택합니다. Git 저장소가 없다는 화면에서는 **create a repository**를 눌러 같은 경로에 만듭니다. 새 저장소에 `app`, `collector`, `docs`, `.github`가 들어갔는지 확인한 뒤 변경 파일이 있다면 **Commit to main**을 누릅니다.
3. **Publish repository**를 누르고 이름을 `le-suivi-d-exposition`으로 입력합니다. **Keep this code private**를 해제한 뒤 공개합니다. GitHub 웹에서 기본 브랜치 이름이 `main`인지 확인합니다.
4. 해당 저장소의 **Settings → Pages → Build and deployment → Source**에서 **GitHub Actions**를 선택합니다. 이어 **Actions → 행사 수집 및 Pages 배포 → Run workflow**를 실행합니다. 첫 업로드 직후 실행은 Pages 설정 전이면 배포 단계가 실패할 수 있습니다. Source를 선택하고 다시 실행합니다. [GitHub Pages 게시 설정](https://docs.github.com/en/pages/getting-started-with-github-pages/configuring-a-publishing-source)
5. 워크플로가 성공하면 GitHub Pages 주소 뒤에 `/events.json`을 붙여 브라우저에서 엽니다. 예를 들어 사용자 이름이 `MY-ID`이면 `https://MY-ID.github.io/le-suivi-d-exposition/events.json`입니다. 화면에 행사 JSON이 보이면 앱의 **설정 → 행사 데이터 → 데이터 주소**에 같은 주소를 입력하고 **주소 저장**을 누릅니다. **지금 갱신**을 눌러 수동으로 새로 고칠 수도 있습니다.

Actions는 매일 한국 시간 15시 17분에 실행을 요청합니다. 수집 대상 사이트의 변경과 GitHub 실행 대기열에 따라 완료 시점이 달라집니다. 앱은 16시 30분 이후 알림용 갱신을 시도하고, 마지막으로 정상 수신한 데이터를 기기에 저장합니다. 일정이 멈추면 저장소의 **Actions**에서 워크플로의 실행 기록을 확인하고 수동 실행할 수 있습니다. [예약 작업 정책](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule)

자동 갱신은 공공데이터포털의 전국 행사·축제 공개 데이터 두 곳을 사용합니다. 주최 기관의 대회 요강과 참가 조건은 공식 공지 검토 후 반영합니다. 출처별 수집 범위와 검토 데이터 갱신 방법은 [수집기 안내](collector/README.md)에 있습니다.

## 개발 및 문제 확인

- Android Studio에서 프로젝트 루트를 열고 Gradle JDK 17과 Android SDK Platform 36을 사용합니다. Windows에서는 `gradlew.bat testDebugUnitTest lintDebug assembleDebug`, macOS/Linux에서는 `./gradlew testDebugUnitTest lintDebug assembleDebug`로 확인할 수 있습니다. 디버그 APK는 `app/build/outputs/apk/debug/`에 생성됩니다.
- 디버그 빌드에 기본 피드 주소를 넣고 싶으면 `-PeventFeedUrl=https://MY-ID.github.io/le-suivi-d-exposition/events.json`을 추가하거나 Actions의 저장소 변수 `EVENT_FEED_URL`을 지정합니다.
- Python 3.13이 설치된 환경에서 프로젝트 루트에서 `python -m collector --output docs/events.json`으로 수집을 실행합니다. `docs/events.json`은 앱 빌드 때 오프라인 초기 목록으로도 포함됩니다.
- 수원 기준 거리는 장소 좌표와 수원시청 사이의 직선거리입니다. 좌표가 없는 행사는 거리를 비워 둡니다. 접수 기간이 확인된 행사에만 해당 일정 또는 D-day를 표시하며, 방문 일정과 참가 접수 일정은 다를 수 있으니 신청 전 공식 링크를 확인하세요.
- 기존 앱과 데이터를 유지하며 새 버전을 설치하려면 이전 APK와 같은 릴리스 키로 서명하고 `versionCode`를 올립니다. Android Studio의 **Build → Generate Signed Bundle / APK**에서 릴리스 APK를 빌드할 수 있습니다. 키 파일과 비밀번호는 개인적으로 보관합니다.
