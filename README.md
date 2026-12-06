# 롤체 오버레이

모바일 롤체(TFT)를 하면서 메타 덱 사이트(BROS.GG, OP.GG, 롤체지지 등)를 게임 위에 띄워 보는 안드로이드 앱.

## 설치
[Releases](../../releases/latest)에서 최신 `tft-overlay-v1.N.apk`를 받아 설치하세요.
설치 후에는 앱을 열 때 새 버전이 있으면 "업데이트" 버튼이 나타납니다.

- 안드로이드 8 이상
- 앱을 처음 열면 "다른 앱 위에 표시" 권한을 켜야 합니다.

## 빌드
`main`에 push하면 GitHub Actions가 APK를 빌드해서 릴리스로 올립니다.
서명 키는 저장소 Secrets(`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`)에 있습니다.
