# GitHub Releases 앱 업데이트

P4 Files는 저장소 주소를 앱에 고정해 최신 `update.json`을 확인한다. 저장소와 Release는 APK를 차량에서 받을 수 있도록 공개 상태여야 한다.

## Release assets

각 버전 Release에 차량용 `P4-Files-v<versionName>.apk`와 `update.json`을 올린다. 폰 확인용 `P4-Files-phone-v<versionName>.apk`도 함께 배포할 수 있지만, 차량 앱의 `update.json`은 항상 차량용 APK만 가리켜야 한다. 앱은 아래의 latest manifest URL만 사용하며, APK URL은 버전별 Release 경로와 파일명을 검증한다.

```text
https://github.com/jeonbj005-tech/p4-files/releases/latest/download/update.json
```

```json
{
  "packageName": "com.polestar4.drivefilemanager",
  "versionCode": 57,
  "versionName": "1.47",
  "minimumSdk": 26,
  "apkUrl": "https://github.com/jeonbj005-tech/p4-files/releases/download/v1.47/P4-Files-v1.47.apk",
  "sha256": "APK SHA-256 64자리",
  "size": 12345678,
  "signingCertificateSha256": "서명 인증서 SHA-256 64자리",
  "notes": "업데이트 설명"
}
```

릴리스 작업은 실제 APK에서 `size`, APK SHA-256, 서명 인증서 SHA-256을 계산해 manifest와 Release asset에 기록해야 한다. 예시는 [`update-manifest.example.json`](update-manifest.example.json) 참고.

## 앱 동작

1. 앱 시작 후 하루에 한 번 최신 manifest를 확인하고, 새 버전이면 백그라운드로 내려받는다. 수동 `업데이트` 버튼은 즉시 확인한다.
2. 패키지, 버전, 최소 Android API, 저장소 URL, 크기, APK SHA-256, 현재 설치본과 같은 서명을 확인한다. 다운로드 중단은 Range 요청으로 이어받고, 검증 완료 APK만 설치 UI에 전달한다.
3. 검증된 APK는 자동으로 `P4 Files 업데이트 저장소` DocumentsProvider에 노출된다. 설치 버튼은 파일 선택기 없이 Android 시스템 설치 화면을 바로 연다. 사용자가 시스템 확인 화면에서 설치를 승인해야 한다. 설치 출처 권한이 차량에서 제한되면 Download/USB 저장을 안내한다. APK 저장은 설치 성공으로 간주하지 않는다.
4. 시스템 화면에서 돌아오면 설치된 versionCode와 서명을 확인한다.

APK는 앱 내부 `files/Updates/`에 보관한다. 앱은 검증 후 `P4 Files 업데이트 저장소`의 문서 URI를 만들고 크기·SHA-256을 재확인해 Android 설치기에 읽기 권한을 전달한다. OS 설치 승인은 생략하지 않는다. 자동 업데이트는 다운로드까지 처리하고, 운전 중 설치 화면을 갑자기 띄우지 않도록 설치 화면은 사용자가 업데이트 대화상자에서 시작한다. 저장소는 읽기 전용이고, `MANAGE_DOCUMENTS`는 공급자의 시스템 접근 제한으로만 선언한다.

전체 경로, 권한 비교, API 호환성, 미실행 테스트 항목은 [`docs/AUTO_UPDATE_FLOW.md`](docs/AUTO_UPDATE_FLOW.md)에 기록한다.

## 현재 배포 상태

2026-12-04에 공개 GitHub latest Release를 다시 확인했습니다. 공개 APK 릴리스는 v1.56 / versionCode 66이고, 공개 `main` README는 v1.58을 가리킵니다. 이 로컬 작업본은 v1.94 / versionCode 104이며 GitHub에는 아직 반영되지 않았습니다. 업데이트 화면은 공개본이 설치본보다 낮을 때 그 차이를 표시합니다. 차량 OTA를 하려면 더 높은 versionCode의 APK와 manifest를 공개 Release에 올리고, 현재 차량 설치본과 같은 서명 인증서로 서명해야 합니다. 공개 서명 키는 이 작업 폴더에서 확인되지 않았습니다. Android 시스템 설치 화면에서 사용자가 설치를 승인해야 하며, 실차 GitHub 접근과 설치 정책은 미검증입니다.
