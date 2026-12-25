# 수행평가 캘린더 Android 앱

이 폴더는 수행평가 캘린더의 Android 앱 프로젝트입니다.
현재 앱 화면은 외부 웹사이트를 WebView로 감싸지 않고, Android 코드에서 직접 구성합니다.

## Android Studio에서 실행하기

1. Android Studio 설치
2. `settings.gradle`이 있는 프로젝트 폴더 열기 (GitHub에서 받았다면 저장소 최상위 폴더)
   - Firebase 콘솔에서 Android 앱의 `google-services.json`을 받아 `app/`에 넣습니다. 개인 설정 파일은 저장소에 포함하지 않습니다.
3. Gradle Sync 실행
4. Android 기기 또는 에뮬레이터 선택
5. Run 클릭

## 특징

- Android 네이티브 화면
- 수행평가 등록, 수정, 삭제, 완료 처리
- 이번 주 수행평가 표시
- 개인·그룹 월간 캘린더에 같은 공휴일과 1~8교시 선택지를 사용합니다. 2028년 일정은 정부 월력요항 발표 후 다시 확인해야 합니다.
- 캘린더에서 날짜를 골라 등록 화면을 열기만 하면 초안으로 표시되지 않습니다. 마감일이나 내용을 바꾸면 화면을 다시 열어도 이어서 작성할 수 있습니다.
- 첨부사진은 백그라운드에서 축소해 미리보기로 표시합니다. 사진을 누르면 원본을 열고, X는 과제에서만 사진을 뺍니다.
- 앱 내부 저장소에 수행평가 데이터 저장
- 이메일·Google 로그인과 프로필 설정
- 개인 과제는 휴대폰 전용, 공유는 참여한 그룹에서만 가능 (기존 공개 과제는 개인 과제로 자동 전환)
- 휴대폰 자체 마감 알림, 알림 테스트와 권한 설정
- 초대 코드 기반 그룹 참여와 그룹장 전용 일정 등록·관리

## 빌드와 참고 문서

Java 17 이상과 Android SDK 35를 설치한 뒤 Windows에서 ` .\gradlew.bat assembleDebug`를 실행합니다.
SDK 경로는 Android Studio가 생성하는 `local.properties`에 설정합니다.
배포용 서명키와 `release-signing.properties`는 따로 보관하며 GitHub에 올리지 않습니다.

- [알림 사용법과 검증 범위](LOCAL_REMINDERS.md)
- [Firebase 로그인 설정](FIREBASE_LOGIN_SETUP.md)
- [기존 공개 과제 전환 및 삭제](ASSIGNMENTS_SYNC.md)
- [프로필 화면 검증](PROFILE_UI_QA.md)
- [그룹 기능과 권한·검증 범위](GROUPS.md)

Windows 한글 경로에서 단위 테스트 시작 시 ClassNotFoundException이 발생하면
`./gradlew.bat -I qa-ascii-path.gradle :app:testDebugUnitTest`를 실행하세요.
테스트용 빌드 출력만 TEMP 아래로 옮기며 일반 빌드 경로는 바꾸지 않습니다.

## 1차 변경 적용 순서

1. 로컬 테스트용 Firebase 프로젝트는 `demo-report-calendar`입니다. `firebase.groups.qa.json`으로 Auth·Firestore 에뮬레이터를 실행하고 `node test-group-rules.mjs`를 사용합니다. `test-firestore-rules.ps1`은 운영 프로젝트 API를 사용하므로 에뮬레이터 검증에 사용하지 않습니다.
2. 앱 업데이트를 준비하고 변경된 규칙을 검토한 뒤 승인받아 규칙을 먼저 적용합니다. 새 앱은 이 규칙 없이 회원 가입 증명 기록과 계정 정리를 완료할 수 없습니다. 이전에 만료된 최신 5자리 코드가 다시 유효해질 수 있으므로 교체가 필요하면 그룹장에게 안내하세요.
3. 곧바로 새 앱을 배포하고 구버전 업데이트를 안내하세요. 구버전에서는 공개 과제 조회·저장 및 증명 없는 신규 참여가 차단됩니다. 기존 멤버 조회와 일정 권한은 유지됩니다. 구버전의 계정 삭제는 새 정리 단계를 거치지 않으므로 업데이트 후 진행하세요.

계정 삭제 전 그룹명·개수를 확인하고 재인증합니다. 그룹장인 그룹과 그 일정은 모든 참여자에게서 사라집니다. 삭제 중단 후에는 마이페이지에서 계정 삭제를 다시 선택하고 본인 확인을 거쳐 남은 데이터를 정리합니다. 개인 과제는 삭제하지 않습니다.

## 주의

- 이 앱은 더 이상 `https://report-calendar.vercel.app` 화면에 의존하지 않습니다.
- 앞으로 화면 수정은 `app/src/main/java`와 `app/src/main/res` 안의 Android 파일을 기준으로 진행합니다.
