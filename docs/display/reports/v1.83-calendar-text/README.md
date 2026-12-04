# v1.83 차량 달력 글자 점검

수치 보고서: [display-diagnostics.json](display-diagnostics.json)

## 변경

- 달력 날짜 숫자와 영상 수의 상단 행을 모든 날짜에서 44:56으로 고정해, 영상이 없는 날짜에서도 숫자 폭·기준선이 달라지지 않게 했다.
- 날짜와 영상 합계를 셀 위쪽에 정렬했다.
- 상시·긴급 두 건수는 각각의 글자 길이에 맞게 행 폭을 나눠, 긴 문자열 하나가 셀 폭 전체에서 축소되는 문제를 줄였다.
- 글자 크기 맞춤 시 셀 너비와 TextView 좌우 패딩을 반영했다. 이전 계산은 분류 글자의 실제 사용 가능 폭보다 좁게 잡았다.
- v1.82 로그에서 빈 분류 행의 자식 뷰 수가 0인데도 `textWidth / row.childCount`를 계산해 `ArithmeticException: divide by zero`로 앱이 종료되는 문제를 확인했다. 빈 행은 슬롯 계산 결과가 없도록 처리하고 회귀 테스트를 추가했다.

## 정적 확인

- AAOS 차량 단위 테스트 38개 통과, 폰 단위 테스트 38개 통과.
- `lintVehicleDebug`, `lintPhoneDebug`, `assembleVehicleDebug`, `assemblePhoneDebug` 통과.
- APK versionCode `93`, versionName `1.83`.
- `git diff --check`에서 공백 오류 없음. 기존 `PhoneStatusActivity.kt` 줄바꿈 변환 경고만 출력됐다.

## 화면 확인 상태

- AVD `P4Polestar4FHD1920x1080_API34`의 `wm size`: `1920×1080`; `wm density`: `160dpi`; 회전 0도, 가로 방향.
- v1.83 설치 후 기존 AAOS AVD를 재시작해 앱을 전면 실행했다. `P4DisplayMetrics` 로그: WindowMetrics `1920×1080`; 시스템 인셋 상/하 `76/96px`; 보이는 콘텐츠 `1852×866px`; 논리 밀도 `229dpi` (`1.43125`); 본문 스크롤 영역 `636px`; Automotive·와이드 레이아웃 선택. `MainActivity`가 최상단으로 실행 중이며 v1.83 시작 시 치명적 예외는 없었다.
- Computer Use 에뮬레이터 캡처는 `encode latest capture frame failed: window crop is outside captured monitor`로 실패했다.
- AVD에 DVR endpoint `198.18.37.20:80`이 연결되지 않아 실제 범주별 녹화 건수를 화면에 띄우지 못했다.
- v1.83 MainActivity는 전면 실행돼 창 메트릭을 기록했다. 다만 달력 셀 화면 캡처와 실제 DVR 건수 렌더링은 확인하지 못했다. 실차 검증도 미완료다.

## 산출물

- 차량: `app/build/outputs/apk/vehicle/debug/app-vehicle-debug.apk`
- 폰: `app/build/outputs/apk/phone/debug/app-phone-debug.apk`
- APK는 로컬 빌드이며 공개 배포하지 않았다.
