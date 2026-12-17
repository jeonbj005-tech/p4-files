# P4 Files 차량 앱

Polestar 4 차량에서 DVR 녹화를 확인하고 Google Drive로 전송하는 Android Automotive 앱입니다. 폰 앱과 Wi-Fi Direct 전송 코드는 제거했습니다.

## 유지하는 기능

- 차량 DVR의 월별 달력, 날짜별 녹화 목록, 영상 종류·개수 확인
- DVR 썸네일과 영상 미리보기, 선택 영상 재생
- DVR 원본을 앱 캐시에 먼저 확보하고 Google Drive로 전송
- 업로드 이어받기, 재시도, 대기열 일시정지·재개·취소·삭제
- DVR→Drive 통합 진행률·속도 표시와 네트워크·전송 진단 로그
- Drive 파일 관리, 다운로드, SAF 저장 위치 선택
- GitHub Release 업데이트 확인·다운로드와 P4 Files 가상 업데이트 저장소 등록

차량에서 영상을 선택해 `Drive ↑`를 누르면 Drive로 업로드합니다. 차량 앱은 Google TV 제한 입력 기기 코드 인증을 사용하고 `drive.file` 권한만 요청합니다. 실차 DVR 연결과 실제 Drive 업로드 완주는 차량·계정이 연결된 상태에서 확인해야 합니다.

## 구성

- 단일 차량 변형: `vehicleDebug`
- applicationId: `com.polestar4.drivefilemanager`
- 현재 로컬 작업 버전: 1.96 / versionCode 106
- minSdk 26 / targetSdk 35
- AAOS 개발 기준 AVD: 1920×1080. 이는 실차 논리 DPI나 OEM 앱 창 크기를 보증하지 않습니다.

Google OAuth 값은 저장소 루트의 로컬 `oauth.properties`에서 읽습니다. 이 파일은 Git에 포함하지 말고 Google Cloud의 차량용 OAuth client ID와 secret을 저장합니다. secret은 APK에서 추출할 수 있으므로 서버용 비밀값으로 사용하면 안 됩니다.

## 빌드 및 정적 확인

JDK 17 이상과 Android SDK Platform 35 / Build Tools 35.0.0이 필요합니다.

```powershell
.\gradlew.bat testVehicleDebugUnitTest lintVehicleDebug assembleVehicleRelease
```

다시 빌드한 내부 차량 APK는 `app/build/outputs/apk/vehicle/debug/P4-Files-v1.96-vehicle-debug.apk`입니다. 이 PC의 debug keystore로 서명하며 같은 키로 서명된 내부 설치본과 업데이트 호환됩니다. 공개 OTA 배포에는 차량 설치본과 같은 원래 release keystore가 필요합니다. GitHub 다운로드와 가상 폴더 등록은 자동이며, 업데이트 메뉴를 직접 누르면 Android 설치 화면까지 엽니다. 최종 설치 확인은 사용자가 승인해야 합니다.

## P4.3.0 호환성 확인

[폴스타 한국 업데이트 안내](https://www.polestar.com/kr/manual/polestar-4/2025/software-updates)에 따라 Android Automotive 15를 추가 검증 대상으로 사용합니다. SDK에 `system-images;android-35-ext15;android-automotive;x86_64`를 설치한 뒤 `./tools/New-P4DisplayAvd.ps1 -Api 35`로 별도 FHD AVD를 생성합니다. 실차에서는 주차 중에 원본 저장과 Drive 업로드를 각각 수행하고 파일 크기와 끝부분 재생을 확인합니다. 일반 AAOS 이미지에는 폴스타 DVR 서비스가 없습니다.

원본 크기가 확인된 DVR 영상은 4 MiB씩 읽고, 중간에 끊기면 직접 저장 시 마지막으로 기록한 위치부터, Drive 업로드 시 서버가 승인한 위치부터 재개합니다. 크기를 모르는 파일은 범위 끝을 원본 끝으로 오인하지 않도록 열린 스트림으로 읽습니다.

v1.96은 원본 크기와 128 MiB 여유 공간을 확보할 수 있을 때 앱 전용 캐시에 먼저 저장합니다. 원본 준비 후 DVR 목록 모드를 반환하고 Drive에 업로드합니다. 성공·취소·삭제 시 임시 파일을 지우며, 실패 후 재시도할 때 캐시가 남아 있으면 이어받습니다. 공간 부족 또는 크기 미확인 시 직접 스트리밍합니다.

진단 로그는 내 드라이브의 `P4 Files Diagnostics` 폴더에서 확인합니다. 업로드 후에는 파일명·크기·부모 폴더를 다시 조회합니다.

## 범위

- Google Drive가 유일한 원격 전송 경로입니다.
- 폰 APK, 폰 전용 미디어 갤러리·요청 중계, Wi-Fi Direct는 포함하지 않습니다.
- 차 문 열림 이벤트를 이용한 자동 깨우기는 지원하지 않습니다.
- 운전 중 제한을 우회하지 않습니다. 차량에서는 주차 상태에서 사용해야 합니다.
