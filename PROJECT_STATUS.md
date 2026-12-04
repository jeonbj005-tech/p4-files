# P4 Files 개발 현황

2026-12-04 · DVR 응답 범위 제한·파일목록 모드 복구 / v1.94
- 사용자가 Drive에 올린 v1.93 차량 진단 로그(trace `7b853f23`)에서 120MiB 원본에 대해 Drive HTTP 308 청크 승인과 오프셋 진행은 정상이고, DVR HTTP 본문이 약 20MiB 전후에서 `unexpected end of stream`으로 끊긴 다음 재연결에 DVR 403이 반복되는 것을 확인했다. Drive 거부가 주원인은 아니다.
- 차량 DVR 요청을 12MiB 범위로 제한했다. DVR이 Range 요청을 무시하고 전체 파일(HTTP 200)을 보내도 앱은 범위 크기만 읽고 연결을 닫으며, 다음 요청은 Drive가 승인한 오프셋에서 다시 시작한다. 206 Content-Range의 시작/끝과 조기 종료도 검사한다.
- DVR이 파일목록 모드 해제/DVR unavailable 403을 반환하면 응답 본문을 진단 로그에 보존하고, 모드 재진입 후 같은 승인 오프셋에서 재연결한다. DVR 내부 재시도 대기를 지수 증가 대신 1초로 고정했다. 이미 끝난 FAILED 항목은 새 APK 설치만으로 자동 재개되지 않으므로 차량에서 해당 항목의 재시도를 눌러야 한다.
- `testVehicleDebugUnitTest` 39개 통과, `lintVehicleDebug`, `assembleVehicleDebug`, `git diff --check` 통과. APK 정적 정보: `app/build/outputs/apk/vehicle/debug/P4-Files-v1.94-vehicle-debug.apk`, 7,707,950 bytes, SHA-256 `D29CF902B6C165C6F108D0C6A3A6C17B6F2E1A7386AC7F3BFC1DD412DD417C93`; package `com.polestar4.drivefilemanager`, versionCode 104, versionName 1.94.
- Debug 서명 인증서 SHA-256은 `6B52F3243AA4F93433772C9FEB61E1FA1AE76A0BCADFD20E9242C996949627FD`다. 같은 debug 키 설치본과 업데이트 호환되며 공개 release 키 서명본을 대체하지 않는다.
- `emulator-5554` AAOS AVD(1920×1080, API 34)에 설치하고 MainActivity가 실행 중임을 확인했다. 에뮬레이터에는 차량 DVR endpoint가 없고 실차 USB 디버깅도 연결되지 않아 수정 동작의 실차 전송 완주는 아직 미검증이다.
- GitHub는 수정하지 않았다. 공개 Release v1.56/code 66, 공개 `main` README v1.58 상태이며 이 로컬 v1.94 변경은 아직 미게시다.

2026-12-04 · DVR→Drive 업로드 통합 표시·빠른 재연결 / v1.93
- DVR 영상 업로드는 단일 `DVR_UPLOAD` 작업으로 Drive에 직접 스트리밍한다. 대기열·알림은 `Drive 업로드` 한 줄로 표시하고, 상세 DVR 읽기/Drive 쓰기 카운터는 진단 로그에만 남긴다.
- Drive 승인 단위를 8MiB에서 4MiB로 줄여 체크포인트와 재개 응답을 더 자주 받는다. DVR 스트림의 읽기 대기 제한은 120초에서 30초로 줄였고, 중간 종료 시 Drive가 승인한 오프셋부터 차량 스트림을 재연결한다.
- 네트워크 오류가 나면 Worker의 10초 backoff 대신 1초 지연의 후속 작업을 연결한다. `Result.retry()`에는 10초 하한이 있어 1초 설정이 적용되지 않기 때문이다. 재시도 카운트·진행 위치·resumable session은 유지한다.
- `testVehicleDebugUnitTest`, `lintVehicleDebug`, `assembleVehicleDebug` 성공. APK: `app/build/outputs/apk/vehicle/debug/P4-Files-v1.93-vehicle-debug.apk`, 7,950,395 bytes, SHA-256 `7DABB4B677CB3A61D783267334B7AE3B39AB103DC3DEB849AD5C208BA7AEB275`; package `com.polestar4.drivefilemanager`, versionCode 103, versionName 1.93.
- APK 서명은 이 PC의 Android debug keystore(SHA-256 `6B52F3243AA4F93433772C9FEB61E1FA1AE76A0BCADFD20E9242C996949627FD`)다. 같은 debug 키로 설치한 내부 앱과 업데이트 호환되며 공개 release 설치본을 대체하지 않는다.
- `emulator-5554` AAOS AVD에 설치·실행 확인. 패널과 앱 창 1920×1080, 임시 밀도 160dpi, 앱 논리 밀도 229dpi, 인셋 상/하 76/96px, 콘텐츠 1852×866px. AVD에는 차량 DVR endpoint가 없고 USB 연결된 실차도 없어 실제 전송 재연결은 미검증이다.
- GitHub는 수정하지 않았다. 공개 Release v1.56/code 66, 공개 `main` README v1.58 상태이며 이 로컬 v1.93 변경은 아직 미게시다.

2026-12-04 · 차량 메뉴 한 줄 통합·버전 정리 / v1.91
- 로컬 작업 버전을 `versionName 1.91` / `versionCode 101`로 통일했다. 상단의 대시캠·전송·업데이트 탭과 현재 화면 작업 버튼을 한 가로줄에 배치했다.
- `lintVehicleDebug`와 `assembleVehicleDebug` 성공. 내부 APK: `app/build/outputs/apk/vehicle/debug/P4-Files-v1.91-vehicle-debug.apk`, 7,699,222 bytes, SHA-256 `5CA3F5625E8BDC71A9C5E42E00D14165F31083CFCEABDDAA830811F4787B7905`; package `com.polestar4.drivefilemanager`, versionCode 101, versionName 1.91.
- v1.91 APK는 이 PC의 Android debug keystore(SHA-256 `6B52F3243AA4F93433772C9FEB61E1FA1AE76A0BCADFD20E9242C996949627FD`)로 서명했다. 같은 debug 키 설치본과만 업데이트 호환되며 공개 release 서명본을 대체하지 않는다.
- 전용 AAOS AVD에 설치·실행했다. 패널은 1920×1080이고 메뉴 5개가 한 줄에 표시된다. 캡처: [v1.91 AVD](docs/display/reports/v1.90-navigation-after/v1.91-reissue.png). 에뮬레이터에 차량 DVR 주소가 없어 DVR 월 목록 로드는 검증하지 않았다.
- GitHub 공개 최신 Release는 v1.56/code 66, 공개 `main` README는 v1.58을 가리킨다. v1.91 로컬 변경은 아직 GitHub에 반영되지 않았다.

2026-11-29 · 전송 정체 방지·고정 상단 메뉴·GitHub 업데이트 / v1.89
- 즉시 새 작업을 연속 등록하던 방식을 제거했다. 업로드·다운로드 I/O 오류는 WorkManager가 같은 작업을 15초 선형 간격으로 재시도한다. Drive resumable session과 마지막 승인 위치를 보존해 이어서 읽고 쓴다. 최대 8회 후 실패로 마감한다.
- 전송 위치가 두 번 연속 전진하지 않으면 같은 4초 정체를 반복하지 않고 실패로 중단한다. HTTP 4xx 영구 오류도 재시도하지 않는다(408, 429 및 Google rate limit은 재시도 허용). 재시도 사유·시도 횟수·마지막 바이트 위치를 로그에 남긴다.
- 모든 화면에 2행 고정 상단 메뉴를 추가해 홈, 대시캠, Drive, 저장소, 전송, 다운로드, 즐겨찾기, 최근, 진단, 업데이트로 이동할 수 있다. 기존 화면별 작업 버튼은 별도 줄에 남는다.
- 업데이트 메뉴는 GitHub latest manifest를 확인하고 새 APK를 자동 다운로드해 SHA-256·패키지·버전·서명을 검증한 뒤 가상 업데이트 저장소에 등록한다. 사용자가 상단 업데이트를 누르면 검증 뒤 시스템 설치 화면까지 자동으로 열며 Android/Polestar 최종 설치 승인은 사용자가 해야 한다.
- `assembleVehicleRelease`와 `lintVitalVehicleRelease` 성공. 내부 APK `app/build/outputs/apk/vehicle/release/P4-Files-v1.89-vehicle-internal.apk`: 1,523,705 bytes, SHA-256 `5F2D7B907479A9DA5335CCB67CDED1A6DF6F3C49FBB7DC728DF2A671917AFC17`. zipalign 및 APK v2/v3 서명 검증 성공; package `com.polestar4.drivefilemanager`, versionCode 99 / versionName 1.89.
- APK는 PC Android debug keystore 서명본이다. 동일 키로 서명된 내부 설치본과만 업데이트 호환되며 공개 release key로 서명된 차량 설치본에는 바로 덮어쓸 수 없다. 공개 GitHub Release는 v1.56/code 66이라 현재 APK 자동 업데이트 공급원으로 사용할 수 없다.
- 전용 AAOS AVD에서 고정 메뉴를 캡처했다: 패널 1920×1080, `wm density` 160dpi, 앱 창 1920×984, 시스템 인셋 상/하 76/96px, 앱 콘텐츠 1852×866px, 리소스 밀도 229dpi. 캡처: [v1.89 상단 메뉴](docs/display/reports/v1.89-fixed-navigation/aaos-screen.png). 실차 창·터치 동작은 미검증이다.
- 단위 테스트는 실행하지 않았다. 실차 DVR 전송 재개와 실차 설치 정책은 USB 디버깅이 꺼져 있어 검증하지 못했다.

2026-11-29 · 차량 내 업데이트 설치 단계 단축 / v1.85
- 새 버전 자동 확인·다운로드와 `files/Updates/` 저장은 기존 구현에 이미 있었다. 검증 APK는 P4 Files 업데이트 DocumentsProvider에 자동 등록된다.
- 설치 버튼에서 문서 선택기를 띄우던 단계를 제거했다. 앱은 읽기 전용 provider URI를 직접 Android 패키지 설치기로 전달하고 URI·크기·SHA-256을 다시 확인한다. 설치 확인은 Android 시스템이 사용자에게 요구하므로 무인/자동 승인은 구현하지 않는다.
- 안전성: 자동 확인은 다운로드까지만 수행한다. 사용자가 업데이트 화면에서 설치를 시작하고, 차량을 안전하게 주차한 상태에서 시스템 설치를 승인해야 한다. 설치 출처 권한이 막혀 있으면 기존 Download/USB 저장 경로를 유지한다.
- PolDock v1.3.17 16개 권한 기준을 다시 확인했다. Manifest 권한은 추가하지 않았고 `INSTALL_PACKAGES`/특권 설치 우회도 사용하지 않는다. 선언·AVD 승인·실차 OEM 승인은 구분하며 실차 권한 상태는 미검증이다.
- 공개 GitHub latest Release/manifest는 v1.56 / versionCode 66, 현재 로컬 소스는 v1.85 / versionCode 95다. 차량 OTA 배포에는 업데이트된 Release와 차량 설치본과 동일한 서명이 필요하다. 로컬 내부 서명은 공개 release key와 다르며 공개 key 파일은 저장소에서 확인되지 않았다.
- 직접 DocumentsProvider URI 전달과 설치 결과는 Polestar 4 실차에서 미검증이다. 차량 USB ADB가 켜져 있지 않아 설치 버전·서명 및 logcat도 조회하지 못했다.
- `assembleVehicleRelease`와 `lintVitalVehicleRelease` 성공. 내부 APK `app/build/outputs/apk/vehicle/release/P4-Files-v1.85-vehicle-internal.apk`: 1,523,705 bytes, SHA-256 `95FA9954CB0BA1EE975C7995FEDC47373B7144BE294D4CADD6EEF809688B8E42`. zipalign 검사와 APK v2/v3 서명 검증 성공. PC debug keystore 서명본이며 실차 설치 호환성은 확인하지 않았다.
- 단위 테스트 및 실차 동적 업데이트는 실행하지 않았다. 현재 APK를 차에 넣으려면 같은 debug 서명으로 설치된 이전 내부 버전 위에 설치하거나, 해당 APK를 차량에서 수동 설치해야 한다. OTA는 GitHub Release가 갱신되기 전까지 v1.56 manifest 때문에 제공되지 않는다.

2026-11-21 · 차량 전용 구성 정리 / v1.84

- 폰용 product flavor와 폰 화면·Drive 요청 중계·저용량 프록시 변환을 제거했다. Wi-Fi Direct 권한·서버·검색 UI도 삭제했다.
- 차량 DVR의 달력·녹화 목록·종류별 개수·썸네일·미리보기·재생과 Drive 직접 업로드·전송 대기열·속도 및 진단 로그는 유지한다. Drive는 유일한 원격 전송 경로다.
- 미사용 폰 상태 JSON 처리와 호출되지 않는 순정 대시캠 외부 앱 실행 코드를 제거했다. 이전 버전 폰 요청 전송 작업은 앱 시작 시 취소한다.
- 차량 단위 테스트 36개, `lintVehicleDebug`, `lintVitalVehicleRelease`, R8 코드 축소·리소스 축소를 포함한 `assembleVehicleRelease`가 통과했다.
- 내부 Release APK `app/build/outputs/apk/vehicle/release/P4-Files-v1.84-stable-internal.apk`: 1,523,705 bytes, SHA-256 `DF4A1EC2DAF2BCF58EDEC17650BCA3F84575203E7CA5B743B8A4533F2662AF72`. APK 정렬과 서명 검증을 통과했다.
- 기존 AAOS AVD에서 v1.83 위에 업데이트 설치 후 `MainActivity` 실행을 확인했고 fatal exception은 없었다. AVD 네트워크가 연결되지 않아 Google Drive·실차 DVR 업로드는 검증할 수 없었으며 화면 배치도 검사하지 않았다.
- 서명은 이 PC의 debug keystore다. 현재 개발 APK와 업데이트 호환되지만 예전 공개 APK 서명(A2…)과 다르며 공개 배포용 서명키가 아니다. 이전 공개 서명본 위에 설치하려면 그 원래 개인키가 필요하다.

2026-11-19 · 차량 달력 글자 폭·상단 정렬 보정 / v1.83

- 날짜 숫자 크기가 영상 수 유무에 따라 달라지고 글자가 좁아지는 원인을 셀의 날짜/영상 폭이 서로 달랐던 점과 분류 글자 폭 계산에서 여백을 이중 차감한 점으로 좁혔다. 날짜 칸을 항상 44%로 유지하고 위쪽 정렬했으며, 분류 폭은 라벨 길이로 나누고 실제 좌우 패딩을 반영해 맞춘다. 이전 v1.82에서 빈 분류 행의 너비를 계산하다 0으로 나눠 앱이 크래시하는 로그도 확인했다. 빈 행을 나누지 않는 계산으로 고치고 회귀 테스트를 추가했다.
- 차량 AVD에서 v1.83을 설치·실행했다. 패널 `1920×1080 @ 160dpi`; 앱 WindowMetrics `1920×1080`, 인셋 상/하 `76/96px`, 콘텐츠 `1852×866px`, 논리 밀도 `229dpi`, 차량·와이드 레이아웃 true. DVR endpoint는 연결되지 않는다. Computer Use 캡처 오류는 `encode latest capture frame failed: window crop is outside captured monitor`라 달력 숫자/분류의 최종 픽셀 모양은 직접 시각 판정하지 못했다. 실차는 미검증이다. 자세한 기록: [v1.83 달력 글자 점검](docs/display/reports/v1.83-calendar-text/README.md).
- 차량·폰 각각 38개 단위 테스트(총 76개), 양쪽 Lint, 양쪽 debug APK 빌드가 통과했다. APK versionCode 93 / versionName 1.83. APK는 로컬 빌드 산출물이며 공개 Release에는 올리지 않았다.
- 차량 APK: `app/build/outputs/apk/vehicle/debug/app-vehicle-debug.apk`; 폰 APK: `app/build/outputs/apk/phone/debug/app-phone-debug.apk`.

2026-11-19 · 차량 달력 날짜·분류 글자 배치 보정 / v1.82

- FHD AAOS 달력 날짜는 셀 상단에 두고 날짜·영상 수 다음에 `상시·긴급`, `서라운드`, `사진`을 각각 고정된 행에 표시한다. 글자 크기는 셀 폭·높이·화면 밀도에 따라 계산하고 날짜와 분류 사이 간격을 확보한다.
- 차량·폰 각각 36개 단위 테스트, 양쪽 Lint, 양쪽 debug APK 빌드가 통과했다. APK versionCode 92 / versionName 1.82.
- AAOS AVD의 `wm size`는 `1920×1080`, 기본 밀도는 `160dpi`다. 현재 AVD는 DVR endpoint `198.18.37.20:80`에 연결되지 않아 실제 녹화 데이터는 읽지 못했다. v1.82의 범주별 숫자가 있는 달력 화면은 이번 AVD 실행에서 새로 캡처하지 못했다. 이전 표본 캡처는 [v1.80 기록](docs/display/reports/v1.80-aaos-selected-day-review/display-current.png)에서 확인할 수 있다.
- 폰 APK는 `720×1600 @ 320dpi` 테스트 화면에서 실행해 날짜 배치를 확인했고, 캡처 뒤 AVD를 기본 `1080×1920 @ 420dpi`로 되돌렸다. 폰 Drive 로그인이 없어 달력에는 기록이 표시되지 않았다. [폰 화면](docs/display/reports/v1.82-aaos-calendar/phone-current.png).
- 컴퓨터 유즈 창 캡처는 `encode latest capture frame failed: window crop is outside captured monitor` 오류로 복구되지 않았다. 해상도는 ADB에서 확인했고 폰 화면은 ADB 캡처로 확인했다. 변경된 앱 APK는 로컬 산출물이며 공개 Release에는 올리지 않았다.
- 차량 APK: `app/build/outputs/apk/vehicle/debug/app-vehicle-debug.apk`; 폰 APK: `app/build/outputs/apk/phone/debug/app-phone-debug.apk`.

2026-11-16 · 선택 날짜 셀과 전체 달력 글자 균형 / v1.80

- 날짜 숫자와 영상 합계 글자가 기록 수에 따라 크기/위치가 달라지던 현상을 없앴다. 모든 날짜가 같은 상단 행과 글자 크기를 쓰고, 분류 건수도 고정된 행 높이와 간격을 사용한다. 선택 날짜는 어두운 브론즈 건메탈 표면과 골드 테두리·날짜로 통일했다.
- 16일 표본(영상 36·상시 34·긴급 1·서라운드 1·사진 1)을 포함한 528개 시험 기록으로 AAOS AVD에서 렌더링했다. 달력 날짜와 합계의 크기 및 기준선이 일치하고 선택 날짜의 모든 분류가 보인다. [선택 날짜 화면](docs/display/reports/v1.80-aaos-selected-day-review/display-current.png), [화면 진단](docs/display/reports/v1.80-aaos-selected-day-review/display-diagnostics.md).
- 차량·폰 각각 36개 단위 테스트, 양쪽 Lint, 양쪽 debug APK 빌드가 통과했다. AAOS AVD 1920×1080 진단은 11/11 통과, 접근성 노드 잘림 0개다. 시험 캐시는 캡처 뒤 제거했다.
- 실차 DPI와 앱 창 인셋은 측정되지 않았으므로 이 결과는 FHD AAOS AVD 확인이다. APK는 로컬 산출물이며 공개 Release에는 배포하지 않았다.

2026-11-16 · 실차 글자 겹침 보완 / v1.79

- 차량 달력 셀에서 날짜와 영상 합계를 윗줄에 분리하고, 상시·긴급은 `·` 구분자로 표시한다. 서라운드와 사진은 독립된 줄을 사용한다. 여유가 많은 셀의 과대 글자와 좁은 셀의 끝 숫자 잘림도 보완했다.
- AAOS API 34 AVD에 표본 DVR 데이터 528개를 넣어 확인한 뒤 캐시를 삭제했다. `영상 171`, `상시 13 · 긴급 1`, `서라운드 1`, 사진 개수가 각각 표시되고, 셀 가장자리에서 끝 숫자가 잘리지 않는 것을 1920×1080 PNG로 확인했다. [FHD AAOS 표본 화면](docs/display/reports/v1.79-aaos-real-car-followup/display-current.png), [화면 진단](docs/display/reports/v1.79-aaos-real-car-followup/display-diagnostics.md).
- 차량·폰 각각 35개 단위 테스트(총 70개), 양쪽 Lint, 양쪽 debug APK 빌드가 통과했다. 두 APK를 각각 `emulator-5556` AAOS와 `emulator-5554` 폰 AVD에 설치하고 시작 화면을 실행했다. AndroidRuntime 치명적 예외는 관찰되지 않았다.
- AAOS AVD 물리/유효 화면 및 캡처는 1920×1080, 기본 밀도 160dpi, 앱 논리 밀도 229dpi다. 진단 11/11 통과, 콘텐츠 영역 1852×866, 잘린 접근성 노드 0개, 세로 넘침 없음이다.
- 이 수치는 AVD 검증이다. Polestar 실차 DPI와 앱 창 인셋은 아직 측정하지 못했고, 실차 표시 결과는 v1.79 차량 APK 설치 후 확인이 필요하다. 시험용 DVR 데이터는 실차 자료가 아니다.
- 차량 APK: `app/build/outputs/apk/vehicle/debug/app-vehicle-debug.apk`; 폰 APK: `app/build/outputs/apk/phone/debug/app-phone-debug.apk`. 공개 Release에는 배포하지 않았다.

2026-11-16 · v1.77 전체 기능 빌드 및 AAOS/폰 AVD 확인

- 폰 갤러리에서 저용량 프록시 재생/생성과 고용량 원본 재생·저장을 분리했다. `PROXY` 요청만 차량 큐에 들어오면 DVR 원본을 앱 캐시에 받아 Media3 Transformer로 높이 360px, H.264/AAC, 약 600kbps MP4로 변환한 뒤 Drive에 별도 업로드한다. 요청하지 않은 영상은 프록시 변환하지 않는다.
- 원본 크기/수신 완료 상태를 프록시 크기/업로드 진행률과 별도로 저장한다. 변환/Drive 업로드 재시도 때 유효한 임시 MP4와 Drive resumable 세션을 구별하고 손상된 결과는 삭제·재생성한다. 업로드가 끝난 뒤 요청 갱신이 실패해도 저장한 Drive 파일 ID로 완료 처리를 다시 시도한다.
- 전송 작업마다 DVR 읽기와 Drive HTTP 쓰기 바이트율을 따로 1초 간격으로 기록한다. 차량 전송 대기열, 진행 알림, `P4TransferRate` 로그에 초당 속도와 단계를 표시하고, Drive 승인 누적량은 별도 진행률로 유지한다.
- 폰 요청은 포그라운드 15초 폴링 외에 네트워크 조건 WorkManager 15분 확인을 예약한다. 백그라운드 실행은 Android 최선형이며 문 열림 이벤트/즉시 차량 깨우기는 지원하지 않는다.
- 차량·폰 각각 단위 테스트 34개, `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug`를 통과했다. 출력된 양쪽 APK는 versionCode 87 / versionName 1.77이며 두 AVD에 설치하고 각 시작 화면을 실행했다.
- 추가 확인: 화면 진단 도구 Python 테스트 5개 통과, `git diff --check` 통과. 두 에뮬레이터에서 앱 프로세스의 치명적 예외는 보이지 않았다.
- AAOS AVD의 물리 해상도·유효 해상도와 캡처는 1920×1080, 기본 밀도 160dpi다. 앱 창 1920×1080, 콘텐츠 영역 1852×866, 차량·와이드 레이아웃 선택, 잘린 접근성 노드 0개, 세로 넘침 없음이다. 상세 캡처·진단은 [v1.77 AAOS 화면](docs/display/reports/v1.77-aaos/display-current.png), [진단 결과](docs/display/reports/v1.77-aaos/display-diagnostics.md), [폰 화면](docs/display/phone-v1.77.png)에 있다.
- AVD에는 실차 DVR endpoint와 Google Drive 로그인 세션이 없어 신규 프록시 인코딩·실제 Drive 업로드 왕복과 처리량은 동적 검증하지 않았다. 따라서 폰 화면은 `Drive 연결 필요`, 차량 화면은 기록 조회 상태로 남아 있다. Drive 쓰기 초당 속도는 클라이언트 HTTP 출력량이며 서버 승인 속도와 구분된다. 직접 Wi-Fi와 OEM 문/전원 이벤트는 미구현/미검증 범위다. 문 열림 이벤트 기반 깨우기는 기존 요청에 따라 보류했다.
- 사용자가 지적한 원본 스크린샷은 실제 `2827×1318`(약 2.14:1)이며 FHD 이미지가 아니다. 그 이미지에는 차량 에뮬레이터 화면과 보조 클러스터 영역이 함께 들어 있다. 이전 답변은 별도로 캡처한 Android 게스트 이미지 `1920×1080`과 혼동해 사용자가 올린 사진 자체도 FHD인 것처럼 잘못 설명했다. 기존 실행 인자는 `-scale 0.95`였고, 현재 차량 AVD는 데이터 삭제 없이 `-scale 1.0`으로 다시 실행했다. Android 게스트 해상도는 1920×1080이지만, 측정된 에뮬레이터 창 클라이언트 영역은 1884×1061이며 Windows 잠금 화면이 전면에 있어 실제 모니터에 표시되는 1:1 화면은 검증하지 못했다.
- 산출물: `app/build/outputs/apk/vehicle/debug/app-vehicle-debug.apk`, `app/build/outputs/apk/phone/debug/app-phone-debug.apk`. APK는 AVD에 설치했으며 공개 Release에는 배포하지 않았다.

2026-11-15 · AAOS FHD 글꼴 확대·달력 카운트 표시 검증 / v1.76

- 차량 글꼴의 계산을 바로잡아 1920px 창에서 기준 글꼴에 1.2배 반응형 비율을 적용한다. 이전 `dvrText`의 `/1.25` 보정이 확대값을 상쇄하던 문제를 제거했다. 달력 날짜는 셀 상단에 두고 영상 합계와 종류별 수를 2열로 나눠 표시한다.
- AAOS API 34 AVD에서 시험 기록 59개(영상 59·상시 57·긴급 1·서라운드 1)를 실제 렌더링해 확인했다. 분류 숫자와 목록 파일명이 모두 표시되고 접근성 트리에서 잘린 노드는 0개다. 캡처 후 시험용 `dvr_cache.json`은 AVD에서 제거했다.
- 패널·캡처 1920×1080, `wm size` 오버라이드 없음, 기본 160dpi, 앱 논리 밀도 229dpi, WindowMetrics 1920×1080. FHD 진단기 11/11 PASS, 세로 넘침 없음. AAOS AVD는 중앙 1920×1080과 보조 528×792 디스플레이를 함께 제공해 창 안에서 중앙 화면이 축소되어 보였다. `hw.multi_display_window=yes`와 호스트 창 95% 배율로 분리해 CUA에서 중앙 앱 화면 전체를 확인했다. 게스트 해상도는 변하지 않았다. 소프트웨어 렌더러(`-gpu software -feature -Vulkan`)로 부팅했다. 이번 디버깅에서는 APK를 다시 빌드하지 않았다.
- `lintVehicleDebug`, `lintPhoneDebug`, `testVehicleDebugUnitTest`, `testPhoneDebugUnitTest`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. 차량·폰 단위 테스트 각각 32개 통과, v1.76 APK를 AAOS 및 폰 AVD에 설치했다. [FHD 시험 화면](docs/display/reports/vehicle-fhd-v1.76.png), [진단 화면](docs/display/reports/display-current.png), [진단 결과](docs/display/reports/display-diagnostics.md).
- 산출물: `app/build/outputs/apk/vehicle/debug/app-vehicle-debug.apk`, `app/build/outputs/apk/phone/debug/app-phone-debug.apk`. AVD의 DVR `198.18.37.20:80`은 연결 시간 초과되어 기록 목록이 로딩 상태에 머문다. 실차 글꼴 DPI와 업로드 경로는 별도 확인이 필요하다.

2026-11-15 · FHD 달력 개수 배치와 끊긴 DVR 업로드 재시도 보완 / v1.72

- 날짜 숫자는 셀 상단에 두고 동영상 합계를 같은 줄 오른쪽에 표시한다. 상시·긴급과 서라운드·사진 개수는 다음 두 줄에 배치하며, 실제 셀 크기와 밀도에 맞춰 글자를 계산한다.
- AAOS AVD `P4Polestar4FHD1920x1080_API34`에서 테스트 기록 59개(상시 57·긴급 1·서라운드 1)를 넣어 화면을 직접 확인했다. 모든 수가 날짜 칸 안에 보이며 잘리지 않는다. 테스트 후 fixture는 제거한다.
- FHD 확인값: 패널·캡처 1920×1080, ADB 크기 오버라이드 없음, 기본 밀도 160dpi, 앱 창 1920×1080, 차량·와이드 레이아웃 선택. 첨부 화면이 작아 보인 원인은 AVD 실행 옵션 `-scale 0.8`이었으며, `-scale 1.0`으로 재실행했다. 이전 답변은 패널 픽셀만 확인하고 창의 렌더 배율을 빠뜨렸다. 디스플레이 진단 11개 검사 통과. computer-use 창 캡처는 모니터 경계 계산 오류로 실패해 ADB 캡처를 사용했다.
- DVR 스트림이 버퍼 도중 끊기면 받은 데이터 중 Drive가 확인할 수 있는 256KiB 경계까지 먼저 업로드하고 그 오프셋부터 다시 연다. DVR 재시도 간격을 10초 선형으로 낮추고, 저장된 대기 작업도 새 정책으로 옮긴다.
- `lintVehicleDebug`, `lintPhoneDebug`, `testVehicleDebugUnitTest`, `testPhoneDebugUnitTest`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. 화면 진단 도구 Python 테스트 5개도 통과했다. 차량·폰 debug APK를 각각 AVD에 설치·실행했으며 양쪽 crash log는 비어 있다.
- 실제 DVR endpoint와 Google Drive 계정은 AVD에 연결되어 있지 않아 실차 업로드 속도와 완주 여부는 미검증이다. 폰 AVD도 Drive 로그아웃 상태다. [폰 화면 캡처](docs/display/phone-v1.72.png).
- 산출물: `app/build/outputs/apk/vehicle/debug/app-vehicle-debug.apk`, `app/build/outputs/apk/phone/debug/app-phone-debug.apk`. [fixture 제거 후 FHD 화면](docs/display/reports/display-current.png), [개수 표시 QA 화면](docs/display/reports/calendar-counts-v1.72.png), [진단 결과](docs/display/reports/display-diagnostics.md).

2026-11-14 · 새 AAOS FHD AVD 재생성·양쪽 앱 재검증 / v1.70

- 기존 개발용 차량 AVD를 제거하고 `P4Polestar4FHD1920x1080_API34`를 새로 만들었다. `emulator-5556`의 물리·유효 해상도와 캡처 모두 1920×1080이며, 크기 오버라이드는 없다. 폰 AVD `P4FilesPhone34`는 `emulator-5554`로 유지했다.
- v1.70 / versionCode 80 차량·폰 APK를 각각 새 AAOS AVD와 폰 AVD에 설치했다. `lintVehicleDebug`, `lintPhoneDebug`, `testVehicleDebugUnitTest`, `testPhoneDebugUnitTest`, `assembleVehicleDebug`, `assemblePhoneDebug`가 모두 통과했고 차량·폰 단위 테스트는 각각 28개 통과했다.
- 새 AAOS 화면 진단: AVD 160dpi, 앱 논리 밀도 229dpi, 앱 창 1920×1080, 시스템 인셋 상/하 76/96px, 안전 콘텐츠 영역 1852×866px, vehicle/wide 레이아웃 선택, 잘린 접근성 노드 0개, 세로 넘침 없음. 진단기 11개 항목 전부 통과했다. [새 AVD 화면·진단 보고서](docs/display/reports/display-diagnostics.md).
- 새 AVD에서 달력 월 이동과 날짜 선택을 실제 터치로 확인하고 11월 화면으로 복귀했다. 앱은 포그라운드에 유지됐고 치명적 런타임 예외는 관찰되지 않았다. 폰 APK도 세로·가로 방향으로 실행·캡처했다.
- 폰의 `차량에 원본 요청` → Drive 요청 메타데이터 → 차량 앱의 15초 포그라운드 폴링 → DVR 원본 Drive 업로드 경로를 구현했다. 다만 테스트 AVD에는 Google 계정 세션과 실제 DVR endpoint가 없어 실제 영상 업로드 왕복은 검증할 수 없었다. 차량 앱을 깨우는 기능은 요청에 따라 구현하지 않았다.

2026-11-14 · FHD 차량 화면 글자 체계 확대 / v1.67

- FHD 차량 레이아웃의 기본 글자 크기를 12% 키우고, 대시캠 달력·선택 날짜·녹화 이름·메타데이터와 조작 버튼 글자를 다시 잡았다.
- 날짜 칸은 날짜와 `영상 N개`를 한 줄에 표시하고 상시·긴급·서라운드·사진 개수를 아래에 정리한다. 6주 달은 칸 높이에 맞춰 한 단계 조밀하게 표시한다.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. v1.67 차량 APK를 FHD AAOS AVD에 설치·실행했다. 앱 창 1920×1080, 인셋 상/하 76/96px, 콘텐츠 1920×908, 잘린 노드 0, 세로 넘침 없음. AVD에 DVR 기록이 없어 실제 종류별 글씨는 실차에서 확인해야 한다. 자동 단위 테스트는 실행하지 않았다. [화면·진단 보고서](docs/display/reports/display-diagnostics.md).

2026-11-14 · 폰 팝업·조작 버튼 차콜/금속 UI 통일 / v1.66

- 미리보기·재생 오류·계정 확인 대화상자와 상단 드롭다운을 차콜 배경, 실버 텍스트, 골드 포인트로 통일했다. Android 시스템 파일 선택기 테마는 유지한다.
- 폰 갤러리의 필터·새로고침·계정·달력 이동 버튼에 새틴 실버/건메탈 그라데이션과 7dp 곡률을 적용했다.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. v1.66 폰 APK를 `P4FilesPhone34` AVD에 설치·실행했고 필터 드롭다운의 다크 스타일을 화면 확인했다. AVD는 Drive 미연결 상태라 영상 미리보기 팝업은 열지 못했다. 자동 단위 테스트는 실행하지 않았다.

2026-11-14 · 달력 날짜별 녹화 종류·영상 개수 표시 / v1.65

- 각 날짜 칸에서 상시·긴급 개수를 나란히, 서라운드·사진 개수는 별도 줄로 표시한다. `영상 N개` 합계는 사진 항목을 제외한다. 접근성 설명에도 종류별 개수와 영상 합계를 담는다.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. v1.65 차량 APK를 FHD AAOS AVD에, 폰 APK를 폰 AVD에 설치했다. 자동 단위 테스트는 실행하지 않았다.
- FHD AVD `emulator-5558`: 패널·캡처 1920×1080, ADB 오버라이드 없음, 앱 창 1920×1080, 상/하 인셋 76/96px, 콘텐츠 1920×908, 잘림 0, 세로 넘침 없음. [최신 화면·측정 보고서](docs/display/reports/display-diagnostics.md).
- AVD에 DVR endpoint가 연결되지 않아 날짜별 개수는 빈 목록 상태로만 화면 확인했다. 실제 영상/사진 종류별 수신은 실차에서 확인해야 한다.

2026-11-14 · 차량 달력 전체 높이·금속 버튼 리디자인 / v1.64

- FHD 차량 달력의 실제 주 행(4~6주)을 패널의 남은 높이에 균등 배분한다. 5주 달도 마지막 날짜 줄이 패널 아래까지 내려오며 날짜 셀은 세로로 가운데 정렬된다.
- MainActivity 버튼 전체를 흑연/새틴 실버 금속 그라데이션으로 통일하고, 활성 상태에만 얇은 골드 테두리를 둔다. 버튼 높이는 38~44dp, 모서리는 5~6dp로 줄였고 서라운드 탭도 같은 규칙을 쓴다.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. 차량 APK를 FHD AAOS AVD에, 폰 APK를 폰 AVD에 설치했다. 자동 단위 테스트는 실행하지 않았다.
- FHD AVD `emulator-5558`: 물리 패널과 스크린샷 1920×1080, ADB 크기 오버라이드 없음, 160dpi, 회전 0. v1.64 앱 창 1920×1080, 상/하 인셋 76/96px, 콘텐츠 1920×908, 앱 논리 밀도 229dpi, 잘림 0, 세로 넘침 없음. [화면·측정 보고서](docs/display/reports/display-diagnostics.md).
- 달력은 해당 월의 주 행을 남는 세로 공간에 균등 배분한다. 2026년 11월 캡처에서 날짜 1~30이 패널 위아래를 채우며, 서라운드 필터는 다른 종류와 같은 높이·금속 스타일로 표시된다. AVD에는 DVR endpoint가 없어 실차 기록은 미검증이다.

2026-11-14 · Polestar 아이콘·차콜/실버/골드 UI와 FHD 차량 화면 비율 조정 / v1.63

- 앱 아이콘을 제공된 Polestar 4 이미지로 교체하고, 이미지에서 추출한 차콜 `#08090A`·`#111213`, 실버 `#B6B7BC`, 골드 `#F9BC01` 팔레트를 차량·폰 화면에 적용했다.
- 차량 달력과 녹화 목록을 1:1 폭으로 배치하고 달력 날짜 칸을 64dp에서 40dp로 줄여 6주 월도 한 화면에 보이게 했다. 차량 조작 버튼은 48dp, 서라운드 필터를 포함한 탭 줄도 48dp로 일치시켰다.
- 전용 AAOS AVD `P4FilesAAOS1920x1080_API34`의 가상 패널과 캡처는 1920×1080, 160dpi 임시값, 회전 0이며 ADB 해상도 오버라이드는 없다. v1.63 앱 창 1920×1080, 시스템 인셋 상/하 76/96px, 콘텐츠 1920×908, 앱 논리 밀도 229dpi, 잘림 0, 세로 넘침 없음. [캡처 및 측정 보고서](docs/display/reports/display-diagnostics.md). 이전 1408×792 AVD는 유지했다.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. 차량 APK는 FHD AAOS AVD에, 폰 APK는 폰 AVD에 설치했다. 자동 단위 테스트는 실행하지 않았다. AVD에는 DVR endpoint가 연결되지 않아 실차 기록/업로드는 확인할 수 없다.

2026-11-14 · 차량 미리보기 Drive 동기화·폰 갤러리 밀도 개선 / v1.62

- 차량은 현재 월의 DVR 미리보기 JPEG와 원본 파일명·종류·크기·녹화 시각 메타데이터를 Drive `P4 Files DVR Thumbnails` 폴더에 자동 업로드한다. 중복 파일명은 건너뛰며, 원본 영상 업로드는 기존 `Drive ↑` 동작으로 유지한다.
- 폰은 전용 폴더를 읽어 원본이 아직 업로드되지 않은 녹화도 미리보기 목록·달력에 가상 항목으로 표시한다. 미리보기만 있는 영상은 재생 대신 차량에서 원본 업로드가 필요하다고 알린다.
- 폰 갤러리는 상단 제목·설명·하단 큰 액션 버튼을 제거하고 달력과 영상 목록을 각각 절반 높이로 배치했다. 필터·새로고침·계정 변경은 작은 상단 조작부로 옮겼다.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. 자동 단위 테스트는 실행하지 않았다. AVD에는 차량 DVR endpoint가 연결되지 않아 실차 썸네일 업로드와 차량→Drive→폰 실데이터 왕복은 아직 확인할 수 없다.

2026-11-14 · 차량 QR 인증·1920×1080 개발 기준·폰 영상 재생 복구 / v1.61

- 개발용 AAOS `emulator-5554`를 1920×1080 가로, 임시 160dpi로 설정했다. 원래 1408×792 / 160dpi 설정은 `%LOCALAPPDATA%\P4FilesDisplayProfile\emulator-5554.json`에 저장해 복구할 수 있다. 이 값은 AVD 테스트 프로파일이며 실차 화면 측정값이 아니다.
- 차량 인증 화면은 Google verification URL QR 코드와 전체 인증 코드를 같은 화면에 표시하고 승인 완료까지 열어 둔다. 코드와 주소를 각각 복사할 수 있다.
- 폰 동영상은 Drive API 스트리밍 요청 시간 제한을 늘리고 리디렉션을 허용한다. 재생 오류 화면에는 Media3 오류 코드와 원인을 표시하며, 사용자가 파일 용량을 확인하고 선택하면 원본을 앱 캐시에 임시 저장한 뒤 재생을 재시도한다. 실제 차량 DVR 영상 재생은 실차 파일로 확인해야 한다.
- AAOS·폰 AVD의 같은 Google Drive 조회에서 60MB DVR 형식 MP4 1개가 보였고, v1.61 폰 AVD에서 Drive 원본 스트리밍 재생을 확인했다. 사용자의 실제 폰 화면은 0개였으므로 실제 폰이 같은 Drive 계정·P4 Files OAuth 연결을 쓰는지는 미확인이다. 빈 화면 안내에 동일 계정 확인을 넣고, 연결된 계정을 바꿔 다시 인증하는 버튼을 추가했다.
- 합성 테스트 MP4는 실제 차량 영상과 무관한 시뮬레이터 샘플이며 Drive 휴지통에 있다. 현재 ADB에는 AAOS와 폰 AVD만 연결되고 사용자의 실제 폰은 연결되지 않아 실차/실폰 계정 및 재생은 확인할 수 없다.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. 이번 변경에서 자동 단위 테스트는 실행하지 않았다.

2026-11-14 · 폰 저용량 미리보기와 원본 저장 / v1.60

- 폰 갤러리 목록에 Drive `thumbnailLink` 미리보기를 추가했다. Drive가 제공하는 작은 정지 썸네일을 사용하므로 전체 영상 스트림을 열지 않고 녹화를 확인할 수 있다.
- 동영상 항목에서는 원본 재생과 원본 저장을 명시적으로 선택한다. 원본 저장은 SAF 위치 선택 후 WorkManager 백그라운드 전송으로 진행하고, 알림 권한을 요청해 전송 상태를 표시한다.
- 합성 테스트 MP4를 AAOS 시뮬레이터의 앱 경로로 Drive에 올리고 폰에서 썸네일 확인 및 원본 다운로드를 확인했다. 다운로드 파일은 123,034바이트였고 합성 원본과 SHA-256이 일치했다. 이는 실차 DVR 업로드 검증이 아니다.
- 사용자가 폰에서 확인한 해당 시뮬레이터 테스트 MP4는 Drive 휴지통으로 옮겼다. 폰 앱 새로고침에서 동영상 0개·사진 0개를 확인했다: `docs/display/phone-no-simulator-media.png`. 현재 ADB 연결 기기는 AAOS `emulator-5554`와 폰 `emulator-5556`뿐이며, 실차 DVR `198.18.37.20:80`은 AAOS AVD에서 시간 초과되어 실차 연동은 아직 검증되지 않았다.
- 현재 차량→Drive 업로드는 원본 크기로 유지한다. 저용량 동영상 프록시 인코딩은 적용하지 않았고, 실차 DVR 전송은 에뮬레이터에서 검증하지 못했다.
- v1.60 `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug`가 성공했다. 자동 단위 테스트는 실행하지 않았다. APK를 AAOS `emulator-5554`와 폰 `emulator-5556`에 설치해 실행했다.
- 폰 캡처: `docs/display/phone-light-preview-final.png`, `docs/display/phone-preview-download-options.png`. 차량 업로드 증거: `docs/display/vehicle-test-upload-success.png`.
- 차량의 5분 깨우기 상태 probe UI/Worker와 JSON relay는 제거 상태이며 자동 단위 테스트 소스와 Gradle test 설정은 유지한다.
- 차량 UI 변경 전 `emulator-5554`를 확인했다: AAOS 패널 1408×792, 160 dpi, ROTATION_0, ADB 크기/밀도 오버라이드 없음. WindowManager 앱 영역 1408×696, 앱 창 프레임 1408×792. 현재 소스는 root 콘텐츠 인셋을 처리한다. Polestar 실차 디스플레이 값은 미검증이다.
- v1.59 `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 모두 성공했다. 사용자 요청에 따라 JUnit 테스트는 다시 실행하지 않았다. APK를 AAOS `emulator-5554`와 폰 `emulator-5556`에 설치해 각각 `MainActivity`와 폰 갤러리 화면을 열었다.
- 폰 AVD에서 저장된 OAuth 세션으로 Drive 하위 폴더 조회가 성공했으며 현재 노출되는 영상·사진은 0개다. 폰 캡처는 `docs/display/phone-gallery-v1.59.png`에 저장했다. 업로드된 DVR 파일이 없어서 영상 스트리밍·사진 열기는 검증하지 못했다.
- AAOS 화면 진단은 `docs/display/reports/display-diagnostics.md`와 JSON/PNG/XML에 저장했다. 현재 AVD는 1408×792@160, 오버라이드 없음이고 앱 논리 밀도는 229dpi였다. WindowMetrics 창 1408×792, 시스템 인셋 상/하 76/96px, 콘텐츠 1408×620, 잘림 0, 세로 스크롤 뷰포트 232dp. 검사기는 요청 기준 1920×1200과 AVD 해상도가 달라 종료 코드 1을 반환했으며 나머지 레이아웃 검사는 통과했다. 실차 값은 미검증이다.
- AAOS AVD에서는 DVR `198.18.37.20:80`에 연결되지 않아 파일목록 요청이 시간 초과됐다. 따라서 실제 DVR→Drive 업로드와 폰 재생 완주는 실차 녹화 영상으로 이어서 확인해야 한다.

2026-11-13 · DVR 스트림 중단 진단·AVD 연동 / v1.58

- 신규 작업 폴더에서 `ANDROID_HOME`을 설정해 차량/폰 린트와 APK 빌드를 통과시켰다. DVR 업로드 단위 테스트도 차량·폰 각각 28개 통과했다.
- 기존 업로드 테스트는 4MiB/70회 기준으로 남아 있었지만 구현은 8MiB/35회였다. 청크 크기를 공용 상수로 묶고, 280MiB 업로드 범위 테스트를 현재 구현과 맞췄다.
- 알려진 DVR 파일 크기보다 원본 스트림이 짧게 끝나는 경우를 `차량 DVR 원본 읽기` 오류로 표시하고, 기존 I/O 재시도 경로에 넣었다. 로컬 HTTP fixture에서 DVR Range 응답, Range 미지원 시 오프셋 건너뛰기, 잘린 스트림 탐지와 재시도 분류를 확인했다.
- API 34 AAOS `Automotive_1408p_landscape`와 Google Play Services 포함 폰 `P4FilesPhone34` AVD를 동시에 켜고 v1.58 APK를 설치·실행했다. AAOS는 DVR `198.18.37.20:80` 파일목록 진입에 실패했다. AVD 경로는 에뮬레이터 NAT `10.0.2.2`를 향하고 DVR ping 응답도 없어 차량 네트워크가 없는 테스트 환경으로 판정했다. 영상 원본 전송은 재현되지 않았다.
- Google Cloud `P4 Files Drive Relay`의 차량 TV OAuth client를 확인하고, 로컬 Git 제외 파일 `oauth.properties`를 채워 두 flavor의 lint·assemble 및 차량·폰 각 28개 단위 테스트를 다시 통과시켰다. 새 debug APK를 두 AVD에 설치했고 차량 `MainActivity`, 폰 `PhoneStatusActivity`가 실행 중이다.
- AAOS 차량 Device Code OAuth, Drive 루트 목록 조회, 폰 OAuth 로그인이 성공했다. 기존 release SHA-1 `A2:18:83:47:12:EC:30:FE:C4:8E:D5:C4:56:04:8E:FA:E4:9C:2E:3A`를 보존하고 폰 debug 패키지용 Android OAuth client를 SHA-1 `C7:D3:E4:65:CF:B4:89:09:B2:15:40:31:A1:16:E1:82:9D:A1:E6:63`로 추가했다. AAOS 5분 상태 관찰은 Drive의 `P4FilesWakeStatus.json`을 갱신했고 폰이 `14:31:02` 기록과 `5분 관찰 종료`를 수신해 차량→Drive→폰 상태 왕복을 확인했다. 각 DVR probe는 `SocketTimeoutException`으로 끝났다. 영상 원본 업로드는 실차 DVR 네트워크에서 검증해야 한다. 폰 로그인 중 Google Play services ANR 대화상자가 잠시 표시됐으나, 이후 상태 파일 수신은 성공했다.

2026-11-13 · 대용량 업로드와 폰 상태 동기화 보강 / v1.58

- Drive resumable 업로드 청크를 4MiB에서 8MiB로 변경해 280MiB 기준 요청 수를 약 70회에서 35회로 줄였다. Drive 청크 응답 대기 180초, DVR 원본 스트림 읽기 대기 120초.
- 폰 앱은 Drive 상태 파일 ID를 캐시하고, ID 접근이 무효면 다시 검색한다. 기존 access token이 만료/거부되면 폰 OAuth 재인증을 1회 시도한다.
- 폰의 제목 상태를 `차량 기록 수신` 또는 `마지막 차량 기록`으로 분리해 표시하며, DVR 응답 오류는 연결 로그에 남긴다. 과거 화면의 로그는 Drive relay 수신이 한 번 성공했지만 DVR probe가 시간 초과된 증거다.
- DVR 백그라운드 probe 연결/읽기 제한을 10초로 늘렸다.
- 확인: `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. 이번 변경의 자동 테스트와 에뮬레이터 OAuth 왕복은 실행하지 않았다.
- 차량 APK `releases/P4-Files-v1.58.apk`: 8,105,851 bytes, SHA-256 `91F32C0D7460C3EFDBE87DA6D32EDCE98BA170FA23F0AE69CD58CBB7CC497357`. 폰 APK `releases/P4-Files-phone-v1.58.apk`: 8,113,775 bytes, SHA-256 `1E50F0439C278C2F96A6C222EAF7FCB8B46C2ED8240C3E486A7D2E51E661F289`. 두 APK 서명 SHA-256은 기존 `7D48CDBF4BD2898796294E6AB8A9626353375AE6A43EB98A661207079DA9B756`와 일치하며 패키지·versionCode 68·minSdk 26을 확인했다.
- 제한: 폰 앱은 현재도 상태 JSON만 읽으며 DVR 영상/목록을 폰으로 보내지 않는다. 업로드 완주, 속도 향상, 현재 계정의 차량-폰 왕복은 실차 미검증.
- 배포: v1.58 APK는 로컬 빌드 산출물이다. 공개 릴리스와 releases/update.json은 갱신하지 않았다. 차량 APK에는 로컬 OAuth 설정값이 포함되므로 공개 업로드 전 별도 검토가 필요하다.
- 에뮬레이터 재현: AAOS 13 차량 및 Android 14 폰에 v1.58 설치. 폰은 Drive 상태 파일을 읽었지만 00:28:55의 오래된 기록을 표시했고, 차량 앱은 Drive 미연결 상태였다. 차량 OAuth 승인이 없어 새 상태 왕복은 아직 미검증이다. 현재 깨우기 테스트는 5분만 기록을 게시한다.
- 새 PC 이식: Gradle Wrapper 8.14.3 추가, README에 JDK/SDK·OAuth 설정·빌드·debug 서명키 이전 절차를 기록했다. wrapper bootstrap 및 두 flavor의 Lint/assemble 통과. OAuth 값·debug keystore·APK는 계속 Git 제외.

2026-11-13 · Polestar 4 디스플레이 기준화 및 반응형 UI / v1.57

- 초기 AVD 캡처에는 P4 Files 대신 P4 Sound가 표시돼 있었고, 기존 MainActivity는 방향·화면 크기 변경을 Manifest에서 받으면서 현재 화면을 다시 구성하지 않았다. UI는 Kotlin 네이티브 View이며 고정 스마트폰 폭은 찾지 못했다.
- 별도 AAOS API 33 AVD `P4DisplayAAOS1920x1200_TEMP160`을 구성했다. 패널 기준은 1920×1200/16:10/15.4인치다. AVD 160dpi는 임시 테스트 프로파일이다. 기존 AVD는 삭제하지 않았다.
- MainActivity는 API 30 이상에서 현재 `WindowMetrics` 폭으로 차량·와이드 레이아웃을 선택하고, 구성 변경 시 기존 화면을 재배치한다. 시스템 바 인셋, 콘텐츠 가시 영역, 화면·레이아웃·호환성 제약 및 세로 스크롤 크기를 `P4DisplayMetrics` 로그로 기록한다. 소스 Manifest 선언과 기존 기능은 변경하지 않았다.
- PolDock v1.3.17 16개 권한 기준을 원본 Manifest와 v1.57 병합 APK에서 대조했다. Media3는 `ACCESS_NETWORK_STATE`, WorkManager는 `WAKE_LOCK`·`RECEIVE_BOOT_COMPLETED`, AndroidX Core는 앱 전용 서명 보호 receiver 권한을 추가한다. 앱 선언, 의존성 병합, AVD 승인, 실차 OEM 승인 상태를 구분했으며 실차 권한 승인과 정확한 호환성 확대 여부는 미검증이다.
- 검증: 차량·폰 각 25개 Kotlin 테스트, 두 flavor Lint·APK assemble 통과. 한글 작업경로의 Gradle worker가 테스트 클래스를 로드하지 않아 ASCII `R:\` 드라이브 별칭에서 Gradle 테스트를 실행했다. Python 화면 검증기 5개 테스트도 통과했다.
- AAOS AVD 기준 결과: 패널 1920×1200, AVD 테스트 밀도 160dpi, 오버라이드 없음. 앱 창 1920×1200, 시스템 인셋 상/하 76/96px, 콘텐츠 가시영역 1920×1028px, vehicle/wide 레이아웃 선택, 잘린 접근성 노드 0개, 유의미한 세로 넘침 없음. 기준 이미지 비교와 차이 수치는 진단 보고서에 저장했다.
- 좁은 창 스트레스 검사: AVD 오버라이드 1280×800@320dpi(임시 값)에서 앱 창 폭 640dp, vehicle=true, wide=false, 콘텐츠 세로 스크롤 뷰포트 114.5dp로 전환했고 잘린 노드는 없었다. 실차 프로파일이 아니다.
- `releases/P4-Files-v1.57.apk` (8,105,583 bytes, SHA-256 `806E1D0DCA62CBF15616A3A9FF1427B6A248D8FE44C8F7E212DA16E2DD880194`), 폰 APK (8,112,639 bytes, SHA-256 `71A3B57B6FD6D5764992488B128FD7E697D5E1A29455D360A49620DF35E37352`)를 로컬 생성했다. 공개 Release에는 올리지 않았다.
- 남은 실차 확인: 실제 논리 DPI·창/인셋·호환성 확대, 터치 간격·스크롤, OEM 권한 승인, DVR 스트림/Drive 연동. Android 공개 앱 API가 프레임워크 내부 호환성 확대 상태를 직접 제공하지 않아 시스템 덤프에 신호가 없으면 미확인으로 남긴다.

2026-11-13 · DVR 업로드 실패 지점 표시 / v1.56

- 실차 사진에는 `RUNNING · 36% · unexpected end of stream`가 함께 보인다. 현재 v1.55 코드에서는 Worker 시작과 진행 체크포인트에서 오류 문구를 비우므로, 사진이 v1.55보다 오래된 설치본인지 또는 같은 task의 예전 작업이 겹쳤는지는 화면만으로 확정할 수 없다.
- v1.56은 원본 연결/읽기 오류와 Google Drive 전송/응답 오류에 단계 접두어를 붙이고, `RETRYING`/`FAILED`에서만 마지막 오류를 표시한다.
- 검증: 차량·폰 Kotlin 컴파일, 두 flavor Lint와 APK assemble 통과. Gradle Test executor는 생성된 테스트 클래스를 `ClassNotFoundException`으로 찾지 못했지만, 두 variant classpath로 JUnitCore를 직접 실행해 각각 21개 테스트 통과. 두 APK를 AAOS API 33 및 Android API 34 에뮬레이터에 설치하고 각각 `MainActivity`/`PhoneStatusActivity`를 전면 실행했다. DVR endpoint는 없어 실차 원본 스트림 재현 불가.
- v1.56 / versionCode 66 차량 APK: 8,303,029 bytes, SHA-256 `2FFB6BDF23750265D7470B68CE5AE9970C2F09C71AF92B0BEA1784C84305CE4B`; 폰 APK: 8,317,637 bytes, SHA-256 `09E485BF6EF09A295501437BE3FD2783E22C3B26A3C991964A7AEDE99754D5D9`. 두 APK의 서명 인증서 SHA-256은 기존과 같은 `7D48CDBF4BD2898796294E6AB8A9626353375AE6A43EB98A661207079DA9B756`.
- [GitHub Release v1.56](https://github.com/jeonbj005-tech/p4-files/releases/tag/v1.56)에 차량 APK, 폰 APK, update.json 업로드. 공개 latest manifest의 버전·차량 APK 크기·SHA-256과 Release asset을 대조했다. AAOS 에뮬레이터에 v1.55 설치 후 앱에서 업데이트 확인을 눌러 v1.56 다운로드 안내가 뜨는 것까지 확인했다. 다운로드 및 시스템 설치 승인 단계는 누르지 않았고, 실차 업데이트 설치는 별도다.

2026-11-13 · DVR 업로드 스트림 재시도 / v1.55

- 사용자 실차 화면: 같은 DVR 영상이 업로드 중 18% 부근에서 실패했다고 보고했고, 다음 사진에는 36% `RUNNING`과 `unexpected end of stream` 문구가 함께 보인다. 에뮬레이터의 280MiB 합성 파일은 Drive 업로드에 성공했으나 실차 DVR 원본 스트림은 이와 별도다.
- 코드에서 확인: `InterruptedIOException`을 사용자 일시정지와 동일 처리해 SocketTimeout을 `PAUSED`로 끝낼 수 있었다. 다른 I/O 실패는 WorkManager 재시도 중에도 큐에 `FAILED`를 써 수동 재시도를 노출했고, 동일 task ID의 재시도 작업을 고유 작업으로 제한하지 않았다.
- 수정: timeout/스트림 I/O는 최대 8회 자동 재시도하며 저장된 Drive 세션의 승인 위치에서 이어간다. 재시도 대기 중은 `재시도 대기`로 표시하고 수동 재시작을 막는다. task별 고유 WorkManager 작업으로 중복 실행을 차단하며, 업로드가 진행되면 이전 오류 문구를 지운다.
- 검증 완료: 차량·폰 각각 21개 단위 테스트, `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과. v1.55 / versionCode 65 두 APK를 AAOS API 33 및 Android API 34 에뮬레이터에 설치·실행했고 크래시는 관찰되지 않았다. AAOS 에뮬레이터의 DVR endpoint는 제공되지 않아 DVR 영상 업로드는 재현할 수 없었다.
- 로컬 APK: `releases/P4-Files-v1.55.apk` (8,102,087 bytes, SHA-256 `7D19E38A88734437EF429D76CD8B930AF21E04588584BDA377B3AEE111272670`), `releases/P4-Files-phone-v1.55.apk` (8,109,175 bytes, SHA-256 `9C7F0FF4D69348A146575C74D10377563F937EC25524F3E3265C054CA1D37C13`). APK는 로컬 산출물이다.

2026-11-13 · Drive 토큰 복구 / v1.54

- 차량 화면에서 DVR 응답이 `normal`인데 Drive 대용량 업로드가 `TOKEN_ERROR: Bad Request`로 끝나고, 폰 상태가 갱신되지 않는 사례를 확인했다. 코드상 토큰 갱신 응답의 `error` 값을 버려 `error_description=Bad Request`만 보였고, 거부된 refresh token도 `connected`로 취급해 재로그인 경로가 막힐 수 있었다. 실제 Google OAuth error code는 다음 차량 로그 확인 전까지 확정하지 않는다.
- `invalid_grant`는 차량 Drive 세션을 정리하고 다시 연결하도록 분류한다. 전송 대기열과 resumable 세션은 유지하며, 대기열에 Drive 연결 액션을 제공한다. `temporarily_unavailable` / `server_error`는 영구 실패 대신 WorkManager 재시도 대상으로 둔다. 다른 OAuth 설정 오류도 별도 코드로 표시한다.
- 추가 단위 테스트는 만료 토큰, 잘못된 클라이언트, 일시적 OAuth 오류 분류를 확인한다. v1.54 / versionCode 64.
- 검증 완료: 차량·폰 각각 단위 테스트 20개 통과, `lintVehicleDebug` / `lintPhoneDebug`, 두 APK assemble 성공. AAOS API 33 및 폰 API 34 AVD에 설치하고 각 앱 화면 전면 실행을 확인했다. 인증 오류 분류, 업로드 대기열의 재시도 보존은 코드 수준에서 확인했다.
- 로컬 APK: `releases/P4-Files-v1.54.apk` SHA-256 `EF195E7D2FF0528082CE96557C1199D78C1C9EFF3679DA46359C11B3FCE810BE`; `releases/P4-Files-phone-v1.54.apk` SHA-256 `6947A8263411BB816B5A7796AFC3935B331A21DDAD020E3473CFDF33FE75D667`. APK는 로컬에만 보관한다.
- 미검증: 사진의 실제 OAuth 오류가 `invalid_grant`인지, 재인증 후 실차의 폰 상태 왕복, 280MB DVR 영상 전체 업로드 완료. 따라서 차량에서 재연결 후 실패 항목을 재시도하고, Drive 동기화와 실제 전송을 확인해야 한다.

2026-11-13 · 차량·폰 UI 리프레시 / v1.53

- 다크 네이비 바탕, 청록-블루 포인트, 얇은 경계선과 눌림 피드백으로 차량·폰 UI를 통일했다. 파일 카드와 목록의 글자 크기, 간격, 터치 영역도 조정했다.
- 차량 대시캠 달력은 높이를 줄이고 날짜별 녹화 종류를 색상 점과 전체 개수로 표시한다. 선택한 날짜의 종류별 개수는 기존 필터 탭에서 확인한다. 오른쪽 목록 독립 스크롤과 대시캠 시작 화면은 유지했다.
- 휴대폰 상태 화면은 연결 상태 카드, 최근 기록 영역, 큰 하단 액션 버튼으로 재구성했다. 데이터 흐름과 DVR 접근 로직은 변경하지 않았다.
- 버전 1.53 / versionCode 63. `assembleVehicleDebug`, `assemblePhoneDebug` 성공. APK: `releases/P4-Files-v1.53.apk` SHA-256 `8EE8164FD465742D410A7ED71A25818D538DD2F86AE5C1932FB52DDAAEDDA5E8`; `releases/P4-Files-phone-v1.53.apk` SHA-256 `E1E4EA26D074BAFD64481092B8DDC772F3768315324E1A92AB8F1D08762BEFF1`.
- 자동 테스트와 에뮬레이터 화면 확인은 실행하지 않았다. 따라서 UI 배치·터치 영역·글자 크기는 빌드 성공까지만 확인했고, 차량 해상도에서 시각 검증과 새 APK의 자동 업데이트 배포는 남아 있다. APK는 로컬에만 보관한다.

2026-11-13 · 폰↔차량 Drive 연동·대용량 업로드 진단 / v1.52

- 인증 경로 결함을 코드에서 확인: 차량은 GMS 사용 가능 여부에 따라 전체 `drive` Android AuthorizationClient 또는 TV Device Code `drive.file`로 갈렸다. 현재 등록된 차량 클라이언트는 TV/Limited Input이고 폰은 별도 Android 클라이언트이므로 차량은 TV Device Code로 고정해 양쪽 모두 `drive.file`로 요청한다. 기존 차량의 레거시 Play Services 토큰은 첫 실행 때 폐기하고 재인증을 요구한다.
- 영향: 차량 Drive 탐색은 앱이 만들었거나 앱 접근을 허용받은 파일에 한정된다. 이 변경으로 전체 Drive 범위 탐색은 차량에서 제공하지 않는다.
- 상태 relay 결함: 차량이 저장한 JSON 파일 ID가 이전 OAuth 상태에서 비롯되어 403 권한 거부가 나도 기존 코드는 `File not found` 문구만 검사해 영구 실패할 수 있었다. 이제 API 오류 reason을 보존하고, 파일이 없거나 접근 불가이면 접근 가능한 동일 상태 파일을 재검색하거나 새 상태 파일을 만든다. Worker 진단에는 오류 코드/reason을 남기되 토큰·URL은 기록하지 않는다.
- 업로드 결함: 알려진 크기의 중간 청크에도 `Content-Range` 전체 크기를 `*`로 보내고 있었다. 실제 파일 크기를 매 청크에 보내며, `308` 응답에 Range가 없어 진행량이 0이면 같은 청크를 최대 3회 요청한 뒤 작업 재시도를 맡긴다. 청크는 1MiB에서 4MiB로 늘려 280MiB 파일의 요청 수를 약 280회에서 약 70회로 줄인다.
- 대시캠 업로드는 `DashcamApi.openStream()`을 Drive resumable 업로드로 직접 연결하며 전체 영상을 차량 저장소에 먼저 복사하지 않는다. Google Drive 문서의 단일 파일 제한은 5,120GB이므로 280MB는 크기 제한 원인이 아니다. [Drive 업로드 제한](https://developers.google.com/workspace/drive/api/reference/rest/v3/files/create), [재개 업로드 절차](https://developers.google.com/workspace/drive/api/guides/manage-uploads)
- 자동 테스트 추가: 알려진/미상 크기 Content-Range, 빈 Range, 비정상 offset, 오래되거나 접근 불가한 relay ID 복구 기준.
- 검증 완료: 차량·폰 각각 17개 unit test, 두 variant Lint, 두 APK assemble 성공. 테스트는 한글 경로에서 Windows Gradle worker가 Kotlin 테스트 클래스를 로드하지 못해 임시 ASCII `P:` 경로로 실행했으며, Gradle 설정에 Kotlin 테스트 출력 디렉터리를 추가했다.
- 에뮬레이터: AAOS API 33 `emulator-5554`와 Android 14 API 34 `emulator-5556`에 v1.52 설치·실행. AAOS AVD에서 GMS 사용 가능 상태에서도 차량 TV Device Code 화면이 열렸고 `DEVICE_CODE_READY` 로그를 확인한 뒤 취소했다. 폰 상태 UI도 실행됐고 최근 로그에서 앱 fatal crash는 없었다.
- 미검증: 두 AVD에 Google 계정이 등록되지 않아 권한 승인, Drive 파일 생성/읽기, 280MB 실영상 업로드를 수행하지 못했다. AAOS AVD에는 Polestar DVR endpoint가 없어 영상 원본 스트림 검증도 불가하다. 실차에서의 Drive 앱 파일 공유 가능성도 실제 왕복으로 확인해야 한다.
- 로컬 APK: `releases/P4-Files-v1.52.apk` SHA-256 `00C26264DFD933E5877541FA11FA01D1F4531F372C40A8A86D86F9F7C6E52018`; `releases/P4-Files-phone-v1.52.apk` SHA-256 `69EC1619037651F03A47FC44573D115F3C48D09E49C8101422262EE7B7FEC087`.
- APK는 `releases/`에 로컬 생성한다. 차량용 빌드에는 로컬 TV OAuth 설정이 포함될 수 있어 공개 Release에는 올리지 않는다.

2026-11-12 · Drive 업로드 재시도·오류 진단 / v1.51

- Drive resumable 업로드는 1MiB 청크로 원본을 스트리밍하며 전체 DVR 파일을 차량 임시 저장소에 복사하지 않는다. 280MB는 크기 제한을 넘는 크기가 아니다.
- 확인된 결함: Drive 408/429/5xx와 일부 rate-limit 응답을 `AuthFailure`로 분류해 전송 Worker가 재시도 없이 실패 처리했다. v1.51에서는 일시 오류를 재시도 가능한 `IOException`으로 전달한다.
- Drive 저장공간 부족 응답을 `DRIVE_STORAGE_FULL`로 분류하고 원인을 대기열 오류에 표시한다. 폰 상태 화면도 Drive API의 상세 오류를 표시한다.
- 차량·폰 APK 빌드와 두 flavor Lint가 통과했다. 실제 Drive 업로드, 저장공간 초과, 차량-폰 JSON 왕복 및 Polestar 실차 동작은 미검증이다.
- 현재 연결된 기기는 Android API 34 일반 에뮬레이터와 API 33 AAOS 에뮬레이터뿐이다. 로컬 APK는 생성하되, 차량 OAuth 값이 포함될 수 있는 APK를 공개 Release에는 올리지 않는다.

2026-11-12 · 폰 OAuth 연결 / v1.50

- 패키지+서명 중복 등록 오류를 피하려고 폰 flavor의 applicationId를 `com.polestar4.drivefilemanager.phone`으로 분리했다. 차량 applicationId와 서명 키는 유지한다.
- Cloud 프로젝트 `P4 Files Drive Relay`에 Android 클라이언트 `P4 Files Phone`을 생성했고, 폰 패키지와 현재 APK SHA-1을 등록했다. OAuth consent는 테스트 모드이며 테스트 사용자만 쓸 수 있다.
- 폰 상태 확인 화면은 전체 Drive 범위가 아닌 `drive.file`만 요청한다.
- 새 폰 앱은 기존 phone APK와 다른 Android 앱으로 설치된다. 앱 데이터는 자동 이전되지 않는다.
- v1.50 / versionCode 60 차량·폰 APK 빌드와 두 flavor Lint가 통과했다.
- 폰 APK를 Android 14 API 34 에뮬레이터 `emulator-5558`에 설치해 `PhoneStatusActivity` 전면 실행을 확인했다. 최근 logcat에서 폰 앱 fatal exception은 없었다.
- 폰의 Google 계정 OAuth 승인, 차량과 Drive 상태 JSON 왕복, Polestar 4 실차 동작은 미검증이다.

2026-11-12 · OAuth 준비 / v1.49

- Google Cloud 전용 프로젝트 `P4 Files Drive Relay` (`p4-files-drive-relay`) 생성, Drive API 활성화, 외부 테스트 동의 화면 생성 및 테스트 사용자 등록 완료.
- 앱 범위로 `drive.file`과 전체 `drive`를 등록. 공개 배포 전에 전체 Drive 범위의 Google 검증 요건을 해결해야 한다.
- 차량 TV/Limited Input 클라이언트 생성. JSON에서 ID/secret을 로컬 `oauth.properties`로 옮겼으며 `.gitignore` 적용을 확인했다. 비밀값은 Git에 넣지 않는다.
- Android OAuth 등록은 `com.polestar4.drivefilemanager` + APK SHA-1 `A2:18:83:47:12:EC:30:FE:C4:8E:D5:C4:56:04:8E:FA:E4:9C:2E:3A` 조합이 이미 사용 중이라는 Google 오류로 거부됐다. 현재 계정에서 확인 가능한 기존 프로젝트의 활성/삭제된 클라이언트에는 이 앱 등록이 없었다. 폰 OAuth는 미완료이며 서명 키를 바꿔 우회하지 않는다.
- versionCode 59 / versionName 1.49로 올려 기존 설치본 위에 설치 가능한 차량 APK를 빌드한다. APK가 공개 배포되면 TV client secret은 추출 가능하다.
- 실차 차량 로그인·폰 연동·Drive 왕복은 미검증.

2026-11-12 · 실제 Automotive 에뮬레이터 및 폰 화면 점검

- 차량 APK v1.48 / versionCode 58을 Android Automotive API 33 AVD `P4FilesAAOS33`에 설치했다. 최초 알림 권한 요청에서 허용한 뒤 `MainActivity`가 포그라운드에 유지되고 달력/목록 화면이 렌더링됐다. 프로세스 크래시는 관찰되지 않았다.
- DVR `198.18.37.20:80` 연결은 8초 후 실패했고 앱은 오류 대화상자와 상태 문구를 표시했다. 이 AVD에는 차량 DVR 서비스가 없어 실차 DVR 동작을 검증한 것은 아니다. 제공되는 AAOS 시스템 이미지 중 API 32는 없어 API 33으로 점검했다.
- 폰 APK v1.48 / versionCode 58을 Android 14 API 34 AVD에서 실행했다. `PhoneStatusActivity`가 유지되고 Drive 재인증 안내가 표시됐다. OAuth 값이 비어 있어 Google 로그인을 진행하지 않았으며 차량-폰 데이터 왕복은 미검증이다.
- 이 점검은 UI 시작/오류 표시 smoke test이며 코드 변경이나 APK 재빌드는 없었다. AAOS 실차, Google Drive 인증·동기화, 차량 데이터 수신은 남은 검증 항목이다.

2026-11-12 · 차량/폰 APK 에뮬레이터 설치 점검

- 차량 APK v1.48을 `CameraAlertSettingsPreview32` 에뮬레이터에 v1.46 위로 설치했고 `MainActivity` 실행을 확인했다. 이 기기는 실제 SDK 31 일반 Android 이미지이며 Automotive feature가 없다. DVR 주소 `198.18.37.20:80` 연결은 8초 후 실패했다.
- 폰 APK v1.48을 `P4SoundPlayStore34` SDK 34 에뮬레이터에 설치했고 `PhoneStatusActivity` 및 Drive 연결/새로고침 UI를 확인했다.
- 앱 프로세스 크래시는 관찰되지 않았다. Google 로그인/Drive 접근은 수행하지 않았고, OAuth 자격 증명도 비어 있어 차량-폰 왕복은 미검증이다. 이 에뮬레이터 점검은 Polestar AAOS 실차 검증을 대체하지 않는다.

2026-11-12 · 차량·폰 Drive 연동 설정 점검

- `TV_OAUTH_CLIENT_ID/SECRET`을 차량 flavor에만 주입하도록 Gradle 설정을 분리했다. 폰 APK에는 차량 OAuth 자격 증명이 포함되지 않는다.
- OAuth 템플릿에 TV OAuth client의 두 값을 명시하고, 같은 Google Cloud 프로젝트·Drive API·`drive.file`·폰 패키지/서명 SHA-1 등록 절차를 README에 추가했다.
- 확인: v1.48 폰 APK 서명 SHA-1 `A2:18:83:47:12:EC:30:FE:C4:8E:D5:C4:56:04:8E:FA:E4:9C:2E:3A` (apksigner 확인).
- 확인: 두 flavor `lint`와 `assemble` 성공(현재 비어 있는 OAuth 설정으로 빌드). 실제 연결용 APK는 OAuth 설정을 채운 뒤 새 versionCode로 다시 빌드해야 한다.
- 미완료: 로컬 `oauth.properties` 부재. Google Cloud OAuth 클라이언트 구성, 실제 APK 재빌드, Drive 왕복 및 차량 로그인은 미검증.

2026-11-12 · v1.48 / versionCode 58 — 차량용·폰용 APK 분리

- 차량 APK: `releases/P4-Files-v1.48.apk`, 8,098,511 bytes, SHA-256 `3230C6D0C233BDC45A760362A6B40A5DA44106ED100B3B6CC6005111A3847167`, 시작 화면 `MainActivity`.
- 폰 확인 APK: `releases/P4-Files-phone-v1.48.apk`, 8,103,395 bytes, SHA-256 `A656239BB88D5E287F1E89CDA33A618367CCE011478A2C9F00D159CE06B9D4AC`, 시작 화면 `PhoneStatusActivity`; INTERNET 외 차량 백그라운드 권한은 없음.
- 두 APK 모두 package `com.polestar4.drivefilemanager`, versionCode 58, minSdk 26, targetSdk 35, 기존 v1.47과 같은 Android Debug 서명 인증서 SHA-256 `7D48CDBF4BD2898796294E6AB8A9626353375AE6A43EB98A661207079DA9B756`. 차와 폰에 각각 설치하며 같은 기기에 동시 설치할 수 없음.
- 폰 앱은 같은 Google 계정의 `drive.file` 범위에서 차량 상태 JSON만 15초 간격으로 읽는다. 영상·사진·목록 권한은 요청하지 않는다. 같은 Google Cloud 프로젝트의 차량/Android OAuth 클라이언트가 앱 파일을 공유하는지는 실차 왕복 검증이 필요하다.
- 차 OAuth 설정: 현재 작업 폴더에 `oauth.properties`가 없고 v1.47 APK의 `TV_OAUTH_CLIENT_ID/SECRET`도 비어 있음. 새 차량 인증과 폰 왕복은 미검증이며, 앱 업데이트 latest manifest는 안정 배포 v1.47을 유지한다.
- 검증: `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 성공. APK 패키지·진입 Activity·서명·권한 정적 확인. `testVehicleDebugUnitTest`는 `DvrStructureTest` `ClassNotFoundException`으로 실행 실패(테스트 클래스 파일은 컴파일됨).

2026-11-12 · v1.47 / versionCode 57

- 깨우기 테스트: 대시캠 화면의 `깨우기 테스트`가 5분 동안 WorkManager 전경 작업으로 DVR `/status`만 15초 간격 확인한다. 파일목록·썸네일·영상 요청이나 DVR 모드 전환은 하지 않는다.
- 기록: 최근 상태 응답/오류와 시각을 앱 내부에 보관하고, 지속 알림에서 중지할 수 있다. 도어 잠금 이벤트를 읽거나 차를 깨우는 기능은 아니다.
- 검증: `lintDebug`, `assembleDebug` 성공. v1.47 APK package/version `com.polestar4.drivefilemanager` / 57 / 1.47, 기존 v1.46과 서명 인증서 일치.
- APK: `releases/P4-Files-v1.47.apk`, 8,288,503 bytes, SHA-256 `23EEF9BB3052DEC4C538C0DB94F2E7BE5DA74559511FFEF796A9EEFE8BE0F417`. 서명 인증서 SHA-256 `7D48CDBF4BD2898796294E6AB8A9626353375AE6A43EB98A661207079DA9B756`.
- 미검증: Polestar 앱 잠금·해제 뒤 DVR 상태 응답, 차량에서 5분 전경 작업 유지 여부.

2026-11-12 · v1.46 / versionCode 56

- 업데이트 저장소: 검증한 APK를 앱 내부 `files/Updates/`에 저장하고 읽기 전용 `DocumentsProvider`를 `P4 Files 업데이트 저장소`로 시스템 문서 선택기에 공개.
- 설치: 설치 버튼에서 `ACTION_OPEN_DOCUMENT`를 열고 사용자가 가상 저장소의 APK를 선택. provider authority·크기·SHA-256을 재확인해 Android 설치 화면으로 전달하며, 사용자 승인과 설치 후 버전·서명 확인은 유지.
- 권한/호환: 앱은 특권 `MANAGE_DOCUMENTS`를 요청하지 않는다. Provider에만 시스템 접근 제한을 선언했고, 기존 external `FileProvider` 경로는 v1.45 대기 설치 및 저장 fallback용으로 유지.
- 검증: `lintDebug`, `assembleDebug`, `assembleRelease` 성공. API 31 AVD에서 `P4 Files 업데이트 저장소` 표시 → v1.46 APK 선택 → Android 설치 확인 → PackageManager versionCode 56 확인까지 완료. 설치 흐름을 확인하기 위해 같은 v1.46 코드를 담은 임시 debug versionCode 55를 출발 버전으로 사용.
- 차량 한계: Polestar 4 실차 DocumentsUI 검색, 설치 정책과 사용자 승인 결과는 미검증.
- APK: `releases/P4-Files-v1.46.apk`, 6,420,506 bytes, SHA-256 `78C15F485DC54C9D82FD201AC69805153A1EC84C8CFDAB5923DA2C610AD2A1F2`. 이전 배포본과 같은 서명 인증서 SHA-256 `7D48CDBF4BD2898796294E6AB8A9626353375AE6A43EB98A661207079DA9B756`.
- 제한: 앱 제거 시 내부 APK도 삭제된다. 차량 DocumentsUI의 provider 검색 및 설치기 전달은 실차에서 확인해야 한다.

2026-11-11 · v1.45 / versionCode 55

- 업데이트 주소: GitHub 최신 manifest URL을 앱에 고정. 앱 시작 시 하루 한 번 확인하고 새 APK를 내려받으며, 수동 업데이트 확인도 유지.
- 검증: manifest와 APK의 package/version/minSdk/Release URL/크기/SHA-256/서명 인증서를 대조. 중단된 다운로드는 Range 응답을 확인해 이어받고, 완성본만 시스템 설치기로 전달.
- 설치: 시스템 설치 확인을 사용자가 승인해야 함. 차량에서 설치 출처가 제한되면 Download 또는 SAF로 지정한 USB 위치에 저장. 설치 후 versionCode와 서명 재확인.
- 권한: 기존 INTERNET, REQUEST_INSTALL_PACKAGES, FileProvider만 사용. 특권 설치 우회 권한 추가 없음.
- 검증: `lintDebug`, `assembleDebug`, `assembleRelease` 성공. APK package/version/minSdk/signature/hash/size 확인.
- APK: `releases/P4-Files-v1.45.apk`, 6,412,314 bytes, SHA-256 `59D077113DC448B514A7797CA3880570BEDF6F3F3F66ADC1DB6AA00D98B35756`.
- 에뮬레이터(API 31)에서 v1.45 설치·실행과 최신 manifest 확인 성공. v1.44는 새 버전 감지 후 다운로드 중 같은 Downloads 파일을 다시 복사해 `ENOENT`로 실패하는 것을 재현했고, v1.45는 APK를 `Updates/`로 분리.
- 따라서 v1.44에서 첫 v1.45 업데이트는 APK 직접 설치/USB 사이드로드가 필요할 수 있음. Polestar 4 실차 설치 및 자동 재개 다운로드는 미검증.

2026-11-10 · v1.44 / versionCode 54

- 대시캠 Drive 업로드: 영상을 차량 Downloads에 먼저 복사하던 경로를 없애고 DVR 응답을 1MB 단위로 Drive에 직접 스트리밍한다. 일반 SAF 업로드도 파일 크기 미상일 때 전체 캐시 복사를 하지 않는다.
- 업데이트: GitHub 최신 manifest URL을 앱 코드에 고정하고 주소 입력/변경 대화상자를 제거했다.
- 검증: `lintDebug`, `assembleDebug`, `assembleRelease` 성공. APK package/version 및 기존 차량 설치본과 같은 서명 SHA-1 확인.
- APK: `releases/P4-Files-v1.44.apk`, SHA-256 `61B95C2F0B814CE0C3966F6D6E729D6D4FE6C037CE0C78BF79FC216312EAED57`.
- GitHub 릴리스: [v1.44](https://github.com/jeonbj005-tech/p4-files/releases/tag/v1.44) 공개. 최신 manifest가 versionCode 54와 APK SHA-256을 반환하고 APK 링크 HEAD 200 및 6,404,066바이트를 확인.
- 차량 실기기 업로드·업데이트와 DVR Range 응답은 미검증.

2026-11-02 · v1.43 / versionCode 53

- 시작 동작: 캐시를 먼저 표시하고 현재 달 DVR 목록을 앱 실행당 한 번 갱신한다. 완료된 과거 달은 월 캐시를 사용한다.
- 썸네일: 조회 후 선택 날짜·활성 종류에서 누락된 최대 50개만 한 번 요청한다. 오늘 기록이 없으면 최신 기록 날짜를 선택한다.
- 검증: `lintDebug`, `assembleDebug`, `assembleRelease` 통과. BuildConfig에 GitHub 최신 manifest URL이 포함되는 것 확인.
- 산출물: `releases/P4-Files-v1.43.apk`, SHA-256 `DA430EC0464D5B80E449342043EEBC891E0BBF7EA264C7FDBA2B224A68C82AB1`.
- 배포: https://github.com/jeonbj005-tech/p4-files/releases/tag/v1.43. 공개 최신 manifest 및 APK의 versionCode 53 / SHA-256 일치 확인.
- 서명: 차량 설치본과 동일한 SHA-1 `A2:18:83:47:12:EC:30:FE:C4:8E:D5:C4:56:04:8E:FA:E4:9C:2E:3A`.
- 차량 검증 필요: 시작 시 현재 달 갱신, 선택 날짜 썸네일 유지/로드, DVR 조회 중 녹화 영향.
- 업데이트: v1.31에서 쓰던 순정 Download 설치 동선을 복구했다. APK를 공용 Download에 저장하고 SHA-256 확인 후 순정 다운로드 앱을 연다. P4 Files에서 설치를 직접 요청하지 않는다.
- 업데이트 차량 검증 필요: 순정 Download 앱 열기와 설치 완료까지 차량에서 확인해야 한다.
- 주소 설정 회귀: v1.42에서 기본 주소가 비어 `업데이트 주소 설정` 대화상자가 표시됨. v1.43 빌드에 `https://github.com/jeonbj005-tech/p4-files/releases/latest/download/update.json`을 기본 내장했다. v1.42에서 v1.43을 받으려면 기존 대화상자에 이 주소를 한 번 입력한다.
