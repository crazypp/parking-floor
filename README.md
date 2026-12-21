# 층층 — 주차 층 기록 앱

지하주차장에 주차한 층을 버튼 한 번으로 기록하고, 홈 화면 위젯에서 바로 확인하는 Android 앱입니다.

- **위젯**: 주차권 모양 위젯에서 층(B1~B7) 버튼을 누르면 바로 저장됩니다.
- **자동 알림**: 등록한 차 블루투스 연결이 출근 시간대에 회사 근처에서 끊기면 "몇 층에 주차했어요?" 알림을 띄웁니다.
- **퇴근 처리**: 차에 다시 타면 그날 기록을 "지난 기록"으로 바꿉니다.
- **기압 기록**: 이벤트 때만 기압계를 3초 켜서 값을 저장합니다 (나중에 층 추천에 쓸 데이터). CSV 로 내보낼 수 있습니다.
- **배터리**: 상주 서비스·주기 작업·GPS 추적 없이 블루투스 이벤트로만 깨어납니다. 회사 지오펜스는 출근 운전 중에만 켭니다.

회사 위치, 차 블루투스 주소, 주차 기록은 폰 안(Room / DataStore)에만 저장되고 외부로 보내지 않습니다.

## 빌드

필요한 것: JDK 17 이상, Android SDK (compileSdk 37, build-tools 36 이상). SDK 경로는 `local.properties` 의 `sdk.dir` 또는 `ANDROID_HOME` 으로 지정합니다.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 릴리즈 서명

`signing/keystore.properties` 가 있으면 그 키로 릴리즈를 서명하고, 없으면 서명 없이 빌드합니다. `signing/` 폴더는 git 에서 제외되어 있습니다.

```properties
# signing/keystore.properties
storeFile=release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

```sh
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
```

## 시험 (debug 빌드)

debug 빌드에는 adb 로 차 연결·끊김을 흉내 내는 수신기가 들어 있습니다 (`DUMP` 권한이 필요하므로 adb shell 에서만 보낼 수 있고, 릴리즈 빌드에는 없습니다). 앱 설정에서 차를 먼저 골라 두어야 합니다.

```sh
# 차 연결 끊김 (force: 출근 시간대·회사 근처 조건 무시)
adb shell am broadcast -a app.cheungcheung.DEBUG_CAR -n app.cheungcheung/.debug.DebugCarReceiver --ez connected false --ez force true
# 회사 지오펜스 진입
adb shell am broadcast -a app.cheungcheung.DEBUG_CAR -n app.cheungcheung/.debug.DebugCarReceiver --ez arrive true
```

`am force-stop` 을 하면 앱을 다시 열기 전까지 블루투스 이벤트를 받지 못합니다. 시험 뒤에는 앱을 한 번 실행하세요.

## 구조

| 패키지 | 내용 |
|---|---|
| `bt` | 차 블루투스 연결·끊김 처리 |
| `geo` | 회사 위치 등록, 출근길 지오펜스 |
| `notify` | 층을 묻는 알림 (커스텀 레이아웃 층 버튼), 다시 알림 |
| `sensor` | 기압 측정 (3초 중앙값) |
| `data` | Room 기록, DataStore 설정, 층 설정, 동작 기록 |
| `widget` | Glance 주차권 위젯 |
| `ui` | Compose 화면 (기록, 설정, 상태 점검 등) |
| `export` | CSV 내보내기 |

Room 스키마는 `app/schemas/` 에 있습니다. 스키마를 바꿀 때는 버전을 올리고 마이그레이션을 추가해서 기존 기록을 유지합니다.

## 라이선스

코드는 [MIT 라이선스](LICENSE)를 따릅니다.

- "층층" 이름과 앱 아이콘·픽토그램은 이 라이선스에 포함되지 않습니다. 이 코드로 앱을 배포할 때는 다른 이름과 아이콘을 써 주세요.
- 포함된 글꼴(Barlow Condensed, IBM Plex Mono)은 SIL Open Font License 를 따릅니다 (`app/src/main/assets/fonts/OFL-*.txt`).
