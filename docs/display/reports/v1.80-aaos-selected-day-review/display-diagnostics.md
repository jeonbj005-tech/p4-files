# P4 Files 디스플레이 진단

- 캡처: 2026-11-16T00:38:14+00:00
- 기기: `emulator-5556` · 앱 `1.80`
- 스크린샷: `1920×1080` · `docs\display\reports\v1.80-aaos-selected-day-review\display-current.png`
- 기준 이미지 비교: 기준 이미지 비교를 실행하지 않았거나 이미지 크기가 다릅니다.
- 디스플레이: 물리 `1920x1080`, 크기 오버라이드 `없음`, 유효 개발 해상도 `1920x1080` (목표 1920×1080); ADB 기본 밀도 `160 dpi`, 밀도 오버라이드 `없음`, 앱 논리 밀도 `229 dpi`
- 앱 WindowMetrics: `{"package": "com.polestar4.drivefilemanager", "activity": "MainActivity", "apiLevel": 34, "windowBoundsPx": {"left": 0, "top": 0, "right": 1920, "bottom": 1080}, "systemBarsInsetsPx": {"left": 0, "top": 76, "right": 0, "bottom": 96}, "contentVisible": true, "contentBoundsPx": {"left": 34, "top": 101, "right": 1886, "bottom": 967}, "contentWidthPx": 1852, "contentHeightPx": 866, "bodyScrollRangePx": 641, "bodyScrollExtentPx": 641, "bodyScrollYpx": 0, "densityDpi": 229, "density": 1.43125, "configWidthDp": 1920, "windowWidthDp": 1341, "smallestWidthDp": 1080, "orientation": 2, "automotiveFeature": true, "vehicleLayout": true, "wideLayout": true, "multiWindow": false, "supportsLargeScreens": true, "resizeableForScreens": true, "compatibleWidthLimitDp": 0, "largestWidthLimitDp": 0, "compatibilityWidthLimitExceeded": false, "targetSdk": 35, "displayId": 0}`
- 차량/와이드 레이아웃 선택: `True` / `True`
- 호환성 제약: 호환 폭 `0` dp, 초과 `False`, 대형 화면 지원 `True`, 화면 크기 조절 `True`
- 런타임 호환성 확대 상태: `unavailable from public app API`. 앱 공개 API는 선언된 제약과 결과 WindowMetrics를 제공하며 프레임워크 내부 확대 상태는 직접 제공하지 않습니다.
- 잘린 접근성 노드: `0` · 세로 콘텐츠 넘침: `False` · 스크롤 필요 시 뷰포트 `447.9dp` (48dp 이상인지 확인)
- 실차 DPI, 앱 창·인셋, 정확한 호환성 확대 상태, 권한 승인: **미검증**

## 자동 검사

- PASS: physicalResolutionRead
- PASS: effectiveResolutionMatches1920x1080DevelopmentTarget
- PASS: wmDensityRead
- PASS: appLogicalDensityRead
- PASS: screenshotMatchesEffectiveDisplay
- PASS: appWindowMetricsRead
- PASS: contentAreaMeasured
- PASS: vehicleLayoutSelected
- PASS: compatibilityConstraintsMeasured
- PASS: noVisibleNodeClipping
- PASS: verticalScrollViewportAtLeast48dpWhenNeeded

## Evidence

- 스크린샷 접근성 트리: `docs\display\reports\v1.80-aaos-selected-day-review\display-current.xml`
- 스크린샷 PNG: `docs\display\reports\v1.80-aaos-selected-day-review\display-current.png`
- ADB 디스플레이/윈도우 덤프: 수집됨
