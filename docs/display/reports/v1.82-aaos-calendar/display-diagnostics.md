# P4 Files 디스플레이 진단

- 캡처: 2026-11-18T15:34:15+00:00
- 기기: `emulator-5556` · 앱 `1.82`
- 스크린샷: `1920×1080` · `docs\display\reports\v1.82-aaos-calendar\display-current.png`
- 기준 이미지 비교: 기준 이미지 비교를 실행하지 않았거나 이미지 크기가 다릅니다.
- 디스플레이: 물리 `1920x1080`, 크기 오버라이드 `없음`, 유효 개발 해상도 `1920x1080` (목표 1920×1080); ADB 기본 밀도 `160 dpi`, 밀도 오버라이드 `없음`, 앱 논리 밀도 `None dpi`
- 앱 WindowMetrics: `logcat에서 찾지 못함`
- 차량/와이드 레이아웃 선택: `None` / `None`
- 호환성 제약: 호환 폭 `None` dp, 초과 `None`, 대형 화면 지원 `None`, 화면 크기 조절 `None`
- 런타임 호환성 확대 상태: `unavailable from public app API`. 앱 공개 API는 선언된 제약과 결과 WindowMetrics를 제공하며 프레임워크 내부 확대 상태는 직접 제공하지 않습니다.
- 잘린 접근성 노드: `0` · 세로 콘텐츠 넘침: `False` · 스크롤 필요 시 뷰포트 `Nonedp` (48dp 이상인지 확인)
- 실차 DPI, 앱 창·인셋, 정확한 호환성 확대 상태, 권한 승인: **미검증**

## 자동 검사

- PASS: physicalResolutionRead
- PASS: effectiveResolutionMatches1920x1080DevelopmentTarget
- PASS: wmDensityRead
- FAIL: appLogicalDensityRead
- PASS: screenshotMatchesEffectiveDisplay
- FAIL: appWindowMetricsRead
- FAIL: contentAreaMeasured
- FAIL: vehicleLayoutSelected
- FAIL: compatibilityConstraintsMeasured
- PASS: noVisibleNodeClipping
- PASS: verticalScrollViewportAtLeast48dpWhenNeeded

## Evidence

- 스크린샷 접근성 트리: `docs\display\reports\v1.82-aaos-calendar\display-current.xml`
- 스크린샷 PNG: `docs\display\reports\v1.82-aaos-calendar\display-current.png`
- ADB 디스플레이/윈도우 덤프: 수집됨
