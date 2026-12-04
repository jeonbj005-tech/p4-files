# Polestar 4 디스플레이 기준

## 개발 기준과 측정값

사용자가 지정한 개발 기준은 1920×1080, 16:9다. AVD의 유효 해상도를 이 크기에 맞춰 달력과 차량 레이아웃을 확인한다. 이는 실차에서 측정한 패널·DPI·앱 창 크기와 같다는 뜻은 아니다. 실차 논리 DPI·시스템 인셋·앱 창·콘텐츠 크기는 실제 차량에서 따로 측정할 때까지 미검증으로 둔다.

| 환경 | 패널/해상도 | DPI | 앱 영역 및 상태 |
|---|---:|---:|---|
| 현재 `P4Polestar4FHD1920x1080_API34` (`emulator-5556`, v1.83) | 물리·유효 1920×1080 가로, 크기 오버라이드 없음 | ADB 기본 160; 앱 논리 229 | 앱 WindowMetrics 1920×1080, 상/하 인셋 76/96px, 보이는 콘텐츠 1852×866px, 본문 스크롤 영역 641px. 차량·와이드 레이아웃 선택. CUA 창 캡처 오류로 달력 셀의 픽셀 렌더링은 미확인; DVR endpoint 없음; 실차 DPI 미검증 |
| 이전 측정 `P4FilesAAOS33` (`emulator-5554`, 당시) | AVD 기본 1080×600, ADB 크기 오버라이드 1920×1200 | 기본 120, 오버라이드 160 | 과거 측정. 현재 동일 serial의 프로파일은 아래 `Automotive_1408p_landscape` |
| 이전 측정 `P4SoundPlayStore34` (`emulator-5556`, 당시) | 1080×600 가로 | 120 | 과거 P4 Sound 화면/오버레이 환경. 현재 동일 serial의 폰 프로파일은 아래 `P4FilesPhone34` |
| 현재 `P4Polestar4FHD1920x1080_API34` (`emulator-5556`) | 새 Android Automotive API 34-ext9 AVD, 물리·유효 1920×1080 가로, 크기 오버라이드 없음 | ADB 기본 160; 앱 논리 229 | v1.70 창 1920×1080, 인셋 상/하 76/96px, 안전 콘텐츠 1852×866px; 차량/와이드 선택, 잘린 노드 0개, 세로 넘침 없음. 월 이동·날짜 선택도 터치 확인. [화면·진단 보고서](reports/display-diagnostics.md). AVD에 DVR endpoint가 없어 목록은 비어 있음; 실차 DPI 미검증 |
| 이전 차량 AVD 삭제됨 `P4FilesVehicleFHD1920x1080_API34` 및 기존 1408p 프로파일 | 이전 AAOS 개발 AVD | 해당 없음 | 사용자가 요청한 새 시뮬레이터 시작에 맞춰 제거하고 위의 새 이름으로 생성함 |
| 이전 폰 확인 AVD `P4FilesPhone34` (`emulator-5554`, API 34) | 1080×1920 세로 | ADB 기본 420 | 과거 폰 UI 점검용. 폰 앱 소스는 v1.84에서 제거했으며 현재 앱 검증 대상이 아님 |
| Polestar 4 실차 | 개발 요청 기준 1920×1080 | 미측정 | 실제 패널·DPI, 앱 창, 시스템 바, 콘텐츠 영역, 호환성 동작과 승인 권한은 미검증 |

`aaos-current.png`와 `phone-current.png`는 초기 진단 때 각 AVD에서 P4 Sound가 앞에 있던 증거다. 이후 P4 Files를 전용 AAOS AVD에 실행해 `p4-before-dashcam.png`와 `p4-before-home.png`를 기준 화면으로 저장했다. AVD에 차량 DVR 주소 `198.18.37.20`은 연결되지 않는다.

`p4-before-notification-dialog.png`는 테스트 AVD의 알림 승인 창, `p4-before.png`와 `p4-before.xml`은 사용할 수 없는 DVR endpoint 오류 창의 초기 증거다. 화면 비교는 팝업이 닫힌 대시캠 기준 이미지와 최종 이미지를 사용한다.

## UI 및 원인 분석

- 차량 화면은 `MainActivity`의 Kotlin 네이티브 Android Views다. Compose, WebView, XML 화면 레이아웃은 없다. 폰 앱 코드는 v1.84에서 제거했다.
- Manifest에는 고정 방향, 화면 크기 호환 모드나 고정 앱 폭이 없다. 화면 치수는 dp/sp를 쓰고 루트에는 가로 스크롤 가능한 액션 줄과 세로 ScrollView가 있다.
- 차량 UI 선택은 Automotive 기능을 우선하며, 호환 차량이 아닌 경우 가로·600dp 조건을 사용한다. 가로 700dp부터 와이드 2단 레이아웃을 선택한다.
- 초기 AVD 스크린샷은 앱이 아닌 P4 Sound가 보였고, 앱 소스에는 구성 변경을 Manifest에서 받으면서 화면을 다시 그리지 않는 경로가 있었다. 앱 창의 현재 폭을 `WindowManager.currentWindowMetrics`로 구하고, 방향·창 크기 변경 때 현재 화면을 다시 배치하도록 수정했다. API 30 미만은 `Configuration.screenWidthDp`를 사용한다.
- 앱은 물리 패널 해상도, 앱 WindowMetrics, 시스템 바 인셋, 루트 콘텐츠 가시 영역을 각각 로그로 남긴다. 이들은 서로 같은 값으로 간주하지 않는다.
- Android 공개 앱 API는 실제 프레임워크 내부 호환성 확대 상태를 그대로 제공하지 않는다. 보고서는 큰 화면 지원·리사이즈 플래그·Manifest 호환 폭 한도와 시스템 덤프 신호를 기록한다. 직접 신호가 없으면 정확한 확대 적용 상태는 미확인으로 둔다.

## AVD 구성 및 복구

전용 Android Automotive API 34-ext9 AVD를 생성하거나 동일 프로파일 설정을 확인한다. AVD의 가상 패널 자체를 1920×1080으로 설정한다. 새로 만드는 경우 차량 AVD 이름을 기존 인스턴스와 구분해 지정한다.

```powershell
.\tools\New-P4DisplayAvd.ps1 -Name P4Polestar4FHD1920x1080_API34
```

이 프로파일은 가상 패널 1920×1080, 초기 방향 가로, 임시 160dpi다. 에뮬레이터 캡처는 1920×1080 픽셀로 출력되지만, 160dpi와 앱 인셋이 Polestar 실차와 같다는 뜻은 아니다.

개발 중인 AAOS AVD에 임시 1920×1080@160 오버라이드를 적용할 때 원래 설정을 저장하고:

```powershell
.\tools\Set-P4DisplayProfile.ps1 -Action Configure -Serial emulator-5554
```

검증 뒤에는 원래 크기·밀도 오버라이드를 복구한다:

```powershell
.\tools\Set-P4DisplayProfile.ps1 -Action Restore -Serial emulator-5554
```

스크립트는 `ro.kernel.qemu=1`인 에뮬레이터에서만 동작한다. 복구 정보는 `%LOCALAPPDATA%\P4FilesDisplayProfile`에 저장하며, 실제 기기는 거부한다.

## 자동 진단 및 화면 비교

앱을 실행하고 디스플레이 덤프, `WindowMetrics` 로그, 접근성 트리, 스크린샷, 레이아웃 판정과 기준 이미지 비교를 저장한다:

```powershell
py -3 tools/verify_display.py --serial emulator-5556 --baseline docs/display/p4-before-dashcam.png
```

결과는 `docs/display/reports/display-diagnostics.json`과 `.md`, 스크린샷 PNG/XML 및 비교 이미지다. 검사 항목은 물리·유효 해상도, 논리 밀도, 앱 창과 콘텐츠 영역, 시스템 인셋, 잘린 접근성 노드, 차량/와이드 레이아웃, 호환성 제약, 세로 콘텐츠 넘침이다. 화면 비교 수치는 시각 변화량이며 기준 이미지와 픽셀이 같아야 한다는 뜻은 아니다.

## AAOS와 일반 Android의 차이

신규 AVD는 Android Automotive 시스템 이미지와 차량 기능 플래그를 가진다. `P4SoundPlayStore34`는 가로 화면이어도 Google Play 일반 Android 이미지라서 Automotive 기능·정책·런처 환경과 다르다. 일반 폰 AVD만으로는 차량 UI 완료 판정을 하지 않는다. AAOS AVD도 Polestar OEM 런처, 실제 차량 정책, DVR, 실차 DPI나 권한 승인을 증명하지는 않는다.

## PolDock v1.3.17 권한 기준 16개

PolDock `app/src/main/AndroidManifest.xml` 선언 목록과 P4 Files 차량 Manifest를 비교했다. Manifest 선언, 테스트 AVD 런타임 승인, 실차 OEM 승인 여부는 별도 상태다.

| PolDock 기준 권한 | P4 Files 원본 Manifest | v1.57 차량 APK 병합 Manifest | AVD 상태 | 디스플레이 필요 | 실차 승인 |
|---|---|---|---|---:|---|
| `SYSTEM_ALERT_WINDOW` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `FOREGROUND_SERVICE` | 선언 | 포함 | 선언; 런타임 팝업 없음 | 아니요 | 미검증 |
| `RECEIVE_BOOT_COMPLETED` | 미선언 | WorkManager에서 병합 | 일반 권한; OEM 정책 별도 | 아니요 | 미검증 |
| `INTERNET` | 선언 | 포함 | 일반 권한 | 아니요 | 미검증 |
| `CAMERA` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `REQUEST_INSTALL_PACKAGES` | 선언 | 포함 | 선언; 설치 출처 AppOp 승인 여부는 별도 | 아니요 | 미검증 |
| `POST_NOTIFICATIONS` | 선언 | 포함 | 이 AVD에서 화면 확인을 위해 허용 | 아니요 | 미검증 |
| `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=28`) | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `ACCESS_FINE_LOCATION` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `ACCESS_COARSE_LOCATION` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `CAR_POWERTRAIN` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `CAR_EXTERIOR_ENVIRONMENT` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `CAR_INFO` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `CAR_SPEED` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `CAR_ENERGY` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |
| `CAR_VENDOR_EXTENSION` | 미선언 | 미포함 | 해당 없음 | 아니요 | 미검증 |

원본 차량 Manifest는 위 표 중 `FOREGROUND_SERVICE`, `INTERNET`, `REQUEST_INSTALL_PACKAGES`, `POST_NOTIFICATIONS`와 비교표 외 `FOREGROUND_SERVICE_DATA_SYNC`를 직접 선언한다. APK 병합 결과에는 AndroidX Media3가 `ACCESS_NETWORK_STATE`, WorkManager가 `WAKE_LOCK`과 `RECEIVE_BOOT_COMPLETED`를 추가한다. AndroidX Core가 서명 보호 수준의 앱 전용 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`을 생성한다. 이는 PolDock의 16개 기준 권한과 별개다. phone APK의 병합 결과에는 `INTERNET`과 앱 전용 서명 권한만 있다.

업데이트 DocumentsProvider의 `MANAGE_DOCUMENTS`는 provider 접근 제한이며 앱 `uses-permission` 선언이 아니다. AVD에서 허용한 `POST_NOTIFICATIONS`와 APK에 병합된 일반 권한은 실차 OEM 승인이 아니다. 디스플레이 측정은 추가 권한을 요구하지 않는다.

## 실차에서 추가 확인할 항목

- `wm size`, `wm density`, 회전, `dumpsys display/window`에서 물리·논리 해상도와 유효 앱 화면을 각각 기록한다.
- P4 Files 실행 중 `P4DisplayMetrics` 로그로 앱 WindowMetrics, 시스템 인셋, 콘텐츠 가시 영역과 실제 선택 레이아웃을 수집한다.
- 화면 잘림, 가로·세로 스크롤, 터치 목표의 실제 크기와 간격을 차량에서 확인한다.
- 시스템이 호환성 확대/레터박스를 적용하는지와 차량 OEM 정책을 확인한다. 현재 API 진단에서 직접 신호가 없으면 계속 미검증으로 남긴다.
- PolDock 권한 16개마다 선언·요청·AVD 승인·실차 OEM 승인 여부를 따로 점검한다. P4 Files에 필요하지 않은 기존 기능/권한은 화면 문제 해결을 위해 제거하지 않는다.
- 실차 DVR 스트림과 Drive 연결을 함께 확인하고 업로드 오류창이나 백그라운드 전환이 UI 진단을 방해하는지 확인한다.
