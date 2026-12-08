# Safety Monitor

## YOLOv5 및 자세 분석 기반 무인매장 이상 상황 · 안전사고 의심 감지 모바일 모니터링 서비스

경희대학교 모바일웹서비스 FinalTerm 프로젝트

---

## 1. 프로젝트 소개

기존 YOLOv5 기반 객체 검출 시스템을 확장하여 무인매장에서 발생할 수 있는 제한 구역 진입 및 쓰러짐 의심 상황을 감지하고, 관리자에게 실시간 모바일 알림과 모니터링 기능을 제공하는 서비스이다.

Edge System에서 실시간 카메라 영상을 분석하여 위험 이벤트를 생성하고, PythonAnywhere에 배포된 Django 서버를 통해 이벤트 정보와 증거 이미지를 관리한다.

관리자는 Android 애플리케이션에서 위험 알림을 수신하고, 이벤트 상세 정보 및 증거 이미지를 조회하여 확인 처리할 수 있다.

### 개발 목적

- 무인매장 내 제한 구역 진입 상황 감지
- 사람의 신체 자세 분석을 통한 쓰러짐 의심 상황 감지
- 위험 이벤트 발생 시 관리자에게 실시간 알림 전달
- 모바일 환경에서 위험 이벤트 조회 및 관리
- Edge, Cloud Server, Mobile Client 간 통합 서비스 구현

---

### 기존 시스템과 최종 서비스의 관계

기존 강의에서 제공한 Image Blog 기능과 Post 모델은 기본 기능 유지를 위해 보존하였다.

최종 안전 감시 서비스에서는 별도의 MonitoringEvent 모델을 통해 위험 이벤트 및 증거 이미지를 관리한다.

기존 Image Blog와 Monitoring 서비스는 동일한 Django 서버 및 데이터베이스를 사용하지만, 서로 다른 모델과 테이블을 사용한다.

위험 이벤트 및 증거 이미지는 기존 Image Blog에 중복 등록하지 않는다.

- 기본 서비스(Image Blog):
  https://kimjinse.pythonanywhere.com/

- 최종 서비스(위험 이벤트 관리):
  https://kimjinse.pythonanywhere.com/admin/monitoring/monitoringevent/

---

## 2. 주요 기능

| 기능              | 설명                                      |
|-----------------|-----------------------------------------|
| F1. 제한 구역 진입 감지 | YOLOv5 및 Polygon ROI 기반 제한 구역 진입 감지     |
| F2. 쓰러짐 의심 감지   | MediaPipe 기반 신체 자세 분석 및 지속 시간 기반 이벤트 판정 |
| F3. 모바일 자동 알림   | Firebase Cloud Messaging 기반 위험 이벤트 알림   |
| 관리자 로그인         | Django REST Framework Token 기반 인증       |
| Dashboard       | 전체, 미확인, 확인 완료 이벤트 현황 제공                |
| 이벤트 목록          | 이벤트 유형 및 확인 상태별 필터링, 페이지네이션             |
| 이벤트 상세          | 발생 시각, 감지 근거 및 증거 이미지 조회                |
| 관리자 확인 처리       | 위험 이벤트 확인 상태 변경 및 확인 시간 기록              |
| Django Admin 관리 | 위험 이벤트 정보, 확인 상태 및 증거 이미지 미리보기          |
| 증거 이미지 보호       | 비공개 저장소 및 인증·권한 기반 이미지 조회               |

### F1. 제한 구역 진입 감지

- YOLOv5 기반 사람 객체 검출
- Polygon ROI 기반 제한 구역 설정
- Bounding Box 하단 중심점 기반 내부·외부 판정
- 지속 시간 및 상태 전이 기반 진입 이벤트 생성
- 지속 체류 중 중복 이벤트 생성 방지
- 제한 구역 이탈 후 재진입 감지
- 위험 이벤트 생성 및 증거 이미지 저장

### F2. 쓰러짐 의심 감지

- MediaPipe Pose Landmarker 기반 신체 자세 추정
- 몸통 기울기, 관절 각도 및 자세 영역 비율 분석
- 복수의 자세 판정 조건 적용
- 의심 자세 지속 시간 기반 이벤트 확정
- 감지 근거 및 증거 이미지 저장
- Hysteresis 및 Crouching Filter 기반 예외 처리
- 쓰러짐 의심 자세의 3초 지속 조건 적용

본 기능은 실제 낙상 동작 자체를 판정하는 것이 아니라, 쓰러짐이 의심되는 자세를 감지하는 기능이다.

### F3. 모바일 자동 알림

- Firebase Cloud Messaging 기반 위험 이벤트 알림
- 관리자 로그인 이후 FCM Device Token 등록
- 이벤트 저장 성공 이후 FCM 메시지 전송
- 중복 이벤트 등록에 따른 알림 중복 발송 방지
- 알림 선택 시 해당 이벤트 상세 화면 이동
- 로그아웃 시 등록된 Device Token 비활성화

---

## 3. 시스템 아키텍처

```mermaid
flowchart TD
    A[실시간 카메라 영상] --> B[Edge System]

    subgraph Edge
        B --> C[YOLOv5 사람 검출]
        C --> D[ROI 기반 제한 구역 판정]
        C --> E[MediaPipe 자세 분석]
        D --> F[위험 이벤트 생성]
        E --> F
    end

    F -->|HTTPS REST API| G[Django Service System]

    subgraph Service
        G --> H[(SQLite Database)]
        G --> I[Private Evidence Images]
        G --> J[Firebase Admin SDK]
    end

    J --> K[Firebase Cloud Messaging]
    K --> L[Android Client System]

    L -->|인증 및 REST API| G
    L --> M[Dashboard 및 이벤트 상세]
    M --> N[관리자 확인 처리]
    N -->|PATCH| G
```

### 시스템별 역할

| 시스템 | 역할 |
|---|---|
| Edge System | 영상 분석, 위험 상황 판정, 이벤트 생성, 증거 이미지 저장 및 전송 |
| Service System | 인증, 이벤트 데이터 관리, REST API 제공, 증거 이미지 보호 및 FCM 전송 |
| Client System | 관리자 로그인, 이벤트 조회, 알림 수신 및 확인 처리 |

---

## 4. 기술 스택

| 구분 | 기술 |
|---|---|
| Edge System | Python 3.11, YOLOv5, PyTorch, OpenCV, MediaPipe |
| Service System | Python, Django 5.2, Django REST Framework, SQLite |
| Client System | Android Native App, Java, Gradle, OkHttp |
| Notification | Firebase Cloud Messaging, Firebase Admin SDK |
| Deployment | PythonAnywhere |
| Authentication | Django REST Framework Token Authentication |
| Communication | REST API, HTTPS |
| Version Control | Git, GitHub |
| Development Tools | Android Studio, Windows PowerShell |

---

## 5. 프로젝트 구조

```text
FinalTerm_Evaluation/
├── Edge_System/
│   ├── config/
│   │   └── roi_config.json
│   ├── monitoring/
│   ├── models/
│   ├── utils/
│   ├── tests/
│   ├── weights/                 # 모델 파일 별도 준비
│   ├── results/                 # 실행 결과, Git 추적 제외
│   ├── monitoring_main.py
│   ├── requirements.txt
│   └── README.md
│
├── Service_System/
│   ├── blog/
│   ├── monitoring/
│   ├── mysite/
│   ├── media/
│   ├── private_media/           # 증거 이미지, Git 추적 제외
│   ├── manage.py
│   ├── requirements.txt
│   └── README.md
│
├── Client_System/
│   ├── app/
│   │   └── src/
│   │       ├── main/
│   │       ├── test/
│   │       └── androidTest/
│   ├── gradle/
│   ├── build.gradle.kts
│   └── gradlew.bat
│
├── docs/
│   └── SOURCE_IMPORT.md
├── tests/
├── .gitignore
└── README.md
```

### 주요 구현 파일

| 시스템 | 파일 | 역할                            |
|---|---|-------------------------------|
| Edge | `monitoring_main.py` | 카메라 영상 처리 및 F1/F2 통합 실행       |
| Edge | `monitoring/roi_event_tracker.py` | 제한 구역 진입 상태 추적                |
| Edge | `monitoring/visualizer.py` | 영상, ROI, 자세 및 상태 패널 시각화       |
| Edge | `config/roi_config.json` | 제한 구역 설정                      |
| Edge | `monitoring/roi_detector.py` | Bounding Box 하단 중심점 기반 ROI 판정 |
| Edge | `monitoring/pose_detector.py` | MediaPipe 기반 신체 관절 좌표 추출      |
| Edge | `monitoring/pose_classifier.py` | 복합 자세 특징 기반 자세 판정             |
| Edge | `monitoring/fall_state_tracker.py` | 쓰러짐 의심 자세의 지속 시간 및 상태 관리      |
| Edge | `monitoring/latest_frame_capture.py` | 최신 카메라 프레임 처리                 |
| Service | `monitoring/models.py` | 위험 이벤트 및 Device Token 모델      |
| Service | `monitoring/views.py` | 위험 이벤트 REST API               |
| Service | `monitoring/fcm_service.py` | Firebase 메시지 생성 및 전송          |
| Service | `mysite/settings.py` | Django 실행 환경 설정               |
| Service | `monitoring/admin.py` | 위험 이벤트 관리 및 증거 이미지 미리보기       |
| Service | `monitoring/storage.py` | 증거 이미지 비공개 저장소 관리             |
| Service | `monitoring/permissions.py` | Edge 및 관리자 접근 권한 분리           |
| Service | `monitoring/test_admin.py` | 관리자 이미지 조회 및 접근 권한 검증         |
| Client | `MonitoringConfig.java` | 로컬 및 클라우드 서버 연결 설정            |
| Client | `TokenManager.java` | 로그인 인증 Token 관리               |
| Client | `MonitoringFcmManager.java` | FCM Device Token 등록 및 비활성화    |
| Client | `MonitoringFirebaseMessagingService.java` | FCM 메시지 수신                    |
| Client | `MonitoringNotificationHelper.java` | Android 알림 생성                 |
| Client | `MonitoringDescriptionFormatter.java` | 이벤트 감지 근거 표시                  |
| Client | `NotificationRouterActivity.java` | 알림 선택 시 이벤트 상세 화면 이동          |
---

## 6. 설치 및 실행 방법

### 6-1. 프로젝트 다운로드

```powershell
git clone https://github.com/wlstp8473/KHU_MobileWebProject_FinalTerm_Evaluation.git

cd KHU_MobileWebProject_FinalTerm_Evaluation
```

### 6-2. Edge System

#### 가상환경 생성 및 의존성 설치

```powershell
cd Edge_System

python -m venv venv

.\venv\Scripts\Activate.ps1

python -m pip install --upgrade pip

pip install -r requirements.txt
```

#### 모델 파일 준비

다음 모델 파일을 준비한다.

```text
Edge_System/weights/
├── yolov5s.pt
└── pose_landmarker_full.task
```

- YOLOv5s: https://github.com/ultralytics/yolov5
- MediaPipe Pose Landmarker: https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker

모델 가중치는 Git 저장소에 포함하지 않으므로 별도로 준비해야 한다.

#### ROI 설정

`config/roi_config.json`에서 카메라 환경에 맞는 제한 구역을 설정한다.

카메라 설치 위치 또는 촬영 환경이 변경되는 경우 ROI 설정을 조정해야 한다.

#### 로컬 영상 모니터링 실행

```powershell
python .\monitoring_main.py `
    --camera 0 `
    --weights .\weights\yolov5s.pt `
    --pose-weights .\weights\pose_landmarker_full.task `
    --roi-config .\config\roi_config.json `
    --output .\results\monitoring_local `
    --device cpu `
    --threads 4 `
    --show
```

`--upload` 옵션을 사용하지 않으면 서버에 이벤트를 등록하지 않고 영상 모니터링을 수행할 수 있다.

#### 클라우드 서버 연결 설정

```powershell
$env:MONITORING_API_URL="https://kimjinse.pythonanywhere.com/api/events/"

$secureToken = Read-Host "Edge API Token" -AsSecureString

$env:MONITORING_API_TOKEN = [System.Net.NetworkCredential]::new("", $secureToken).Password
```

서버에서 발급받은 Edge 계정의 인증 Token을 사용한다.

#### 클라우드 연동 실행

```powershell
python .\monitoring_main.py `
    --camera 0 `
    --weights .\weights\yolov5s.pt `
    --pose-weights .\weights\pose_landmarker_full.task `
    --roi-config .\config\roi_config.json `
    --output .\results\monitoring_cloud_integration `
    --device cpu `
    --threads 4 `
    --show `
    --upload
```

#### 실행 종료

카메라 출력 창에서 `Q` 키를 입력하여 프로그램을 종료한다.

실행 결과는 `results/` 하위 실행 디렉터리에 저장된다.

| 결과 파일 | 설명 |
|---|---|
| `summary.txt` | 전체 실행 및 성능 측정 결과 |
| `frames.csv` | 프레임별 처리 및 판정 기록 |
| `events.csv` | 위험 이벤트 발생 기록 |
| `uploads.csv` | 서버 업로드 결과 |
| `event_images/` | 위험 이벤트 증거 이미지 |

---

### 6-3. Service System

#### 가상환경 및 의존성 설치

프로젝트 루트에서 실행한다.

```powershell
cd Service_System

python -m venv venv

.\venv\Scripts\Activate.ps1

python -m pip install --upgrade pip

pip install -r requirements.txt
```

#### 로컬 환경변수 설정

```powershell
$env:DJANGO_SECRET_KEY = (python -c "from django.core.management.utils import get_random_secret_key; print(get_random_secret_key())")

$env:DJANGO_DEBUG="True"

$env:DJANGO_ALLOWED_HOSTS="localhost,127.0.0.1,10.0.2.2"

$env:FCM_ENABLED="False"
```

운영 환경에서는 고정된 별도의 비밀키를 사용하며 외부 환경변수로 관리한다.

#### 데이터베이스 초기화

```powershell
python manage.py migrate

python manage.py createsuperuser
```

위험 이벤트 등록용 Edge 계정은 `Edge` 그룹에 속하는 활성 일반 사용자로 구성하고, Django REST Framework 인증 Token을 발급받아 사용한다.

#### 서버 실행

```powershell
python manage.py runserver 0.0.0.0:8000
```

로컬 관리자 페이지:

```text
http://127.0.0.1:8000/admin/
```

#### Django 테스트

```powershell
python manage.py check

python manage.py test
```

#### Firebase 설정

FCM 기능을 사용하기 위해 Firebase 서비스 계정 인증 파일을 별도로 준비한다.

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS="<Firebase 서비스 계정 JSON 파일 경로>"

$env:FCM_ENABLED="True"
```

서비스 계정 인증 파일은 Git 저장소 외부에서 관리한다.

---

### 6-4. Client System

#### 실행 환경

- Android Studio
- Android Emulator 또는 Android 기기
- Java 11 소스 호환성
- Android SDK 37
- Minimum SDK 24

#### 실행 방법

1. Android Studio에서 `Client_System` 프로젝트를 연다.
2. 프로젝트의 Gradle 설정을 동기화한다.
3. Firebase 프로젝트에 Android 앱을 등록한다.
4. `google-services.json` 파일을 `Client_System/app/`에 배치한다.
5. `MonitoringConfig.java`에서 서버 연결 환경을 설정한다.
6. Android Emulator 또는 실제 기기에서 앱을 실행한다.
7. 등록된 관리자 계정으로 로그인한다.
8. 알림 권한을 허용한다.

#### 서버 연결 설정

```java
public static final boolean USE_CLOUD = true;
```

| 설정 | 연결 서버 |
|---|---|
| `true` | PythonAnywhere 클라우드 서버 |
| `false` | 로컬 Django 서버 (`10.0.2.2:8000`) |

최종 제출 버전은 클라우드 서버 연결이 활성화되어 있다.

#### Android 테스트 및 빌드

`Client_System` 디렉터리에서 실행한다.

```powershell
.\gradlew.bat clean testDebugUnitTest assembleDebug
```

APK 생성 경로:

```text
Client_System/app/build/outputs/apk/debug/app-debug.apk
```

---

## 7. 환경변수

| 환경변수 | 시스템 | 용도 |
|---|---|---|
| `MONITORING_API_URL` | Edge | 위험 이벤트 등록 API 주소 |
| `MONITORING_API_TOKEN` | Edge | 이벤트 등록 인증 Token |
| `DJANGO_SECRET_KEY` | Service | Django 비밀키 |
| `DJANGO_DEBUG` | Service | Django 개발 모드 설정 |
| `DJANGO_ALLOWED_HOSTS` | Service | Django 허용 호스트 설정 |
| `FCM_ENABLED` | Service | FCM 알림 기능 활성화 여부 |
| `GOOGLE_APPLICATION_CREDENTIALS` | Service | Firebase 서비스 계정 인증 파일 경로 |

실제 비밀번호, 인증 Token 및 비밀키는 Git 저장소에 포함하지 않는다.

---

## 8. REST API

| Method | Endpoint | 설명 | 접근 권한 |
|---|---|---|---|
| POST | `/api-token-auth/` | 인증 Token 발급 | 등록 사용자 |
| POST | `/api/events/` | 위험 이벤트 등록 | Edge |
| GET | `/api/events/` | 위험 이벤트 목록 조회 | 관리자 |
| GET | `/api/events/{id}/` | 위험 이벤트 상세 조회 | 관리자 |
| GET | `/api/events/{id}/image/` | 증거 이미지 조회 | 관리자 |
| PATCH | `/api/events/{id}/` | 이벤트 확인 처리 | 관리자 |
| GET | `/api/dashboard/` | Dashboard 조회 | 관리자 |
| POST | `/api/devices/token/` | FCM Device Token 등록 | 관리자 |
| DELETE | `/api/devices/token/` | FCM Device Token 비활성화 | 관리자 |

### 이벤트 유형

| 값 | 설명          |
|---|-------------|
| `RESTRICTED_ENTRY` | 제한 구역 진입 감지 |
| `FALL_SUSPECTED` | 쓰러짐 의심 감지   |

### 이벤트 상태

| 값 | 설명 |
|---|---|
| `UNCONFIRMED` | 관리자 미확인 |
| `CONFIRMED` | 관리자 확인 완료 |

### 이벤트 등록 처리

- UUID 기반 이벤트 식별
- 동일 이벤트의 중복 등록 방지
- 이벤트 정보 및 증거 이미지 저장
- 데이터베이스 저장 성공 이후 FCM 알림 전송

---

## 9. 통합 검증 및 성능 평가

### 9-1. 사전 기술 검증

| 검증 항목 | 결과 |
|---|---|
| 기존 시스템 비교 실험 | 5개 영상, 일반 객체 게시물 312건 |
| F1 동일 입력 영상 비교 | 949프레임, 기존 일반 게시물 43건, 개선 후 위험 이벤트 1건 |
| F1 ROI 상태 관리 단위 테스트 | 9/9 PASS |
| F2 Pose Lite / Full 비교 | Pose Full 특징값 변동 92.17% 감소 |
| F2 V3 알고리즘 단위 테스트 | 26/26 PASS |
| F2 알고리즘 사전 검증 영상 | 12/13 예상 결과 일치 |
| F2 모의 무인매장 검증 영상 | 5/5 예상 결과 일치 |
| Django 전체 회귀 테스트 | 48/48 PASS |
| Android 단위 테스트 및 APK 빌드 | PASS |

F2의 특징값 변동 감소율은 동일 영상에서 측정한 Jitter 감소율이며, 일반적인 자세 감지 정확도 개선율을 의미하지 않는다.

사전 검증 영상에서는 웅크린 형태의 쓰러짐 자세에 대한 미탐이 발생하였다.

### 9-2. 최종 통합 기능 검증

실시간 웹캠, PythonAnywhere 클라우드 서버 및 Android Emulator를 이용하여 전체 시스템 통합 검증을 수행하였다.

| 검증 항목 | 결과 |
|---|---|
| F1 제한 구역 진입 감지 | PASS |
| F2 쓰러짐 의심 감지 | PASS |
| 위험 이벤트 및 증거 이미지 생성 | 2/2 PASS |
| Edge → Cloud 이벤트 전송 | 2/2 PASS |
| Django 이벤트 등록 및 저장 | 2/2 PASS |
| Django Admin 증거 이미지 조회 기능 | PASS |
| Android 관리자 로그인 | PASS |
| Android 이벤트 목록 및 상세 조회 | PASS |
| Android 증거 이미지 조회 | PASS |
| FCM 메시지 수신 및 알림 표시 | 2/2 PASS |
| 관리자 확인 처리 | 2/2 PASS |
| 최종 DB 검증 | PASS |

### 9-3. 최종 클라우드 실행 환경

- 측정일: 2026년 12월 8일
- Test ID: 5604
- 입력 장치: 실시간 웹캠
- 입력 해상도: 1920 × 1080
- 실행 모드: F1 + F2 통합 모니터링
- 서버: PythonAnywhere 기반 Django
- Client: Android Native App

### 9-4. 최종 영상 처리 성능

| 측정 항목 | 결과 |
|---|---:|
| 전체 실행 시간 | 438.15초 |
| 전체 캡처 프레임 | 12,765 |
| 실제 처리 프레임 | 2,595 |
| 성능 측정 프레임 | 2,585 |
| 건너뛴 프레임 | 10,166 |
| 종료 시 미처리 프레임 | 4 |
| 평균 카메라 FPS | 29.13 |
| 전체 처리 FPS | 5.92 |
| 평균 처리 FPS | 5.93 |
| 평균 추론 시간 | 118.71ms |
| P95 추론 시간 | 162.30ms |
| 평균 전체 처리 시간 | 168.70ms |
| P95 전체 처리 시간 | 222.09ms |
| 최대 전체 처리 시간 | 2,903.32ms |
| 평균 Pose 추론 시간 | 27.59ms |
| P95 Pose 추론 시간 | 34.66ms |
| 평균 Frame Age | 17.58ms |
| P95 Frame Age | 32.00ms |
| 500ms 초과 프레임 처리 간격 | 29회 |
| 프레임 수량 정합성 | PASS |

초기 10개 워밍업 프레임은 성능 측정에서 제외하였다.

Latest Frame Capture 방식을 적용하여 최신 영상 프레임을 중심으로 처리하였다.

카메라 입력 속도보다 영상 분석 속도가 낮아 일부 프레임을 건너뛰었으며, 짧은 시간 동안 발생하는 위험 상황은 감지하지 못할 가능성이 존재한다.

건너뛴 프레임의 비율은 객체 검출 실패율 또는 위험 이벤트 미탐률을 의미하지 않는다.

### 9-5. 최종 데모 이벤트

| 항목 | F1 제한 구역 진입 | F2 쓰러짐 의심 |
|---|---|---|
| Event ID | 23 | 24 |
| 발생 프레임 | 955 | 1867 |
| 발생 시각(KST) | 16:07:29 | 16:09:57 |
| 이벤트 유형 | RESTRICTED_ENTRY | FALL_SUSPECTED |
| 서버 전송 | 성공 | 성공 |
| 증거 이미지 저장 | 성공 | 성공 |
| FCM 수신 및 표시 | 성공 | 성공 |
| 관리자 확인 상태 | CONFIRMED | CONFIRMED |

최종 통합 실행에서 제한 구역 진입 이벤트 1건과 쓰러짐 의심 이벤트 1건을 생성하였으며, 총 2건 모두 서버에 정상 전송하였다.

F2 이벤트의 관리자 확인 처리는 데모 영상 촬영 종료 후 별도로 수행하였다.

### 9-6. FCM 알림 처리 결과

| 측정 항목 | F1 | F2 |
|---|---:|---:|
| FCM 메시지 수신 | 성공 | 성공 |
| Android 알림 표시 | 성공 | 성공 |
| 수신부터 알림 표시 로그까지의 시간 | 7ms | 9ms |

평균 Android 내부 알림 처리 로그 간격은 8ms로 측정되었다.

해당 수치는 Android Logcat의 메시지 수신 시각과 알림 표시 로그 시각의 차이이며, Edge에서 모바일까지의 전체 알림 전달 시간을 의미하지 않는다.

### 9-7. 최종 클라우드 데이터 검증

| 항목 | 결과 |
|---|---:|
| 생성된 위험 이벤트 | 2건 |
| 서버 업로드 성공 | 2건 |
| 서버 업로드 실패 | 0건 |
| FCM 메시지 수신 및 표시 | 2건 |
| 확인 완료 이벤트 | 2건 |
| 미확인 이벤트 | 0건 |
| 증거 이미지 존재 | 2건 |
| 활성 관리자 Device Token | 1개 |
| 최종 DB 검증 | PASS |

최종 시연 환경에서 위험 이벤트 생성, 서버 전송, 증거 이미지 저장, 모바일 알림 수신 및 관리자 확인 처리가 정상적으로 이루어졌다.

위 결과는 해당 실험 환경에서의 검증 결과이며, 모든 운영 환경에서의 감지 정확도나 알림 전달 성공을 보장하지 않는다.

---

## 10. 보안 적용 사항

- Django REST Framework Token 기반 API 인증
- Edge 이벤트 등록 권한과 관리자 조회·확인 권한 분리
- HTTPS 기반 클라우드 통신
- Django 운영 환경 DEBUG 비활성화
- 운영 환경 Session 및 CSRF Cookie 보안 설정
- Firebase 서비스 계정 인증키 외부 관리
- 인증 Token 및 비밀번호의 Git 추적 제외
- Android APK 내부 고정 인증 Token 제거
- Android 로그인 인증 Token 메모리 관리
- 외부 서버에 대한 평문 HTTP 통신 제한
- 증거 이미지의 비공개 저장 및 인증 기반 조회
- UUID 기반 중복 이벤트 등록 방지
- Django Admin 접근 권한 기반 증거 이미지 조회
- 증거 이미지 응답에 private 및 no-store 캐시 제어 적용
- 인증되지 않은 사용자의 증거 이미지 직접 접근 제한
- 동일 UUID 이벤트 재등록에 따른 중복 알림 방지
- 로그아웃 시 관리자 Device Token 비활성화
- DB Commit 이후 신규 이벤트에 대한 FCM 알림 요청

---

## 11. 한계점 및 개선 방향

| 한계점 | 향후 개선 방향 |
|---|---|
| 고정 카메라 및 단일 인원 중심의 감지 | 다양한 촬영 환경 검증 및 다중 객체 추적 |
| 신체 가림 및 카메라 각도에 따른 ROI 판정 한계 | 위치 추정 및 ROI 설정 개선 |
| 웅크린 형태의 쓰러짐 자세에서 미탐 발생 | 시간적 자세 변화 및 추가 특징 분석 |
| 일부 정상 자세에 대한 오탐 가능성 | 정상 및 예외 자세 데이터 확대 |
| 쓰러짐 의심 자세 기반 판정 | 시간 연속성을 고려한 행동 분석 확장 |
| CPU 기반 영상 처리 성능 | GPU 가속 및 추론 모델 경량화 |
| 처리 속도에 따른 일부 프레임 생략 | 프레임 처리 효율 및 추론 최적화 |
| FCM 전송 실패 가능성 | 알림 재전송 및 전송 이력 관리 |
| DB Commit 이후 동기적인 FCM 전송 처리 | 비동기 작업 큐 기반 전송 구조 개선 |
| 앱 프로세스 종료 시 로그인 상태 유지 불가 | 안전한 세션 유지 및 알림 수신 구조 개선 |
| 모의 무인매장 환경의 제한적인 통합 검증 | 다양한 실제 기기 및 매장 환경 검증 |

본 프로젝트는 위험 상황의 감지 및 관리자 확인을 지원하는 프로토타입이며, 실제 안전사고 예방 또는 응급 대응을 보장하지 않는다.

---

## 12. 개발 진행 현황

- [x] 기존 시스템 비교 실험
- [x] F1 ROI 알고리즘 사전 검증
- [x] F2 자세 분석 알고리즘 사전 검증
- [x] F3 적용 전 기존 시스템 동작 검증
- [x] 최종 프로젝트 구성 및 기존 소스코드 도입
- [x] 통합 실행 환경 구성
- [x] F1 제한 구역 진입 감지 구현
- [x] F2 쓰러짐 의심 감지 구현
- [x] Django 위험 이벤트 REST API 구현
- [x] Android 모바일 모니터링 기능 구현
- [x] F3 FCM 자동 알림 구현
- [x] 로컬 전체 통합 검증
- [x] PythonAnywhere 클라우드 배포
- [x] 클라우드 전체 통합 검증
- [x] Edge 및 Android UI 개선
- [x] 최종 소스 코드 보안 개선
- [x] 데모 영상 촬영
- [x] 최종 보고서 작성 및 제출

---

## 13. 기존 코드 및 오픈소스 출처

- 중간평가 프로젝트: https://github.com/wlstp8473/KHU_MobileWebProject_Midterm_Evaluation_02
- 기존 코드 도입 기준 커밋: `c9d8096`
- YOLOv5: https://github.com/ultralytics/yolov5
- MediaPipe: https://github.com/google-ai-edge/mediapipe
- Django: https://github.com/django/django
- Django REST Framework: https://github.com/encode/django-rest-framework
- Firebase Cloud Messaging: https://firebase.google.com/docs/cloud-messaging

기존 소스코드 도입 및 초기 변경 내역은 `docs/SOURCE_IMPORT.md`에 기록하였다.

YOLOv5의 기존 AGPL-3.0 라이선스 및 저작권 표시를 유지한다.

---

## 14. 프로젝트 링크

- GitHub:
  https://github.com/wlstp8473/KHU_MobileWebProject_FinalTerm_Evaluation

- 기본 서비스(Image Blog):
  https://kimjinse.pythonanywhere.com/

- 최종 위험 이벤트 관리 서비스:
  https://kimjinse.pythonanywhere.com/admin/monitoring/monitoringevent/

- Django Admin:
  https://kimjinse.pythonanywhere.com/admin/

- 위험 이벤트 REST API:
  https://kimjinse.pythonanywhere.com/api/events/

프로젝트 공통 요구사항인 기존 Image Blog 기능은 유지하되, 최종 위험 이벤트 및 증거 이미지는 Monitoring 서비스를 통해 관리한다.

위험 이벤트 관리 페이지 및 REST API는 인증과 접근 권한 확인을 거쳐 이용할 수 있다.

---

Kyung Hee University · Mobile Web Service · FinalTerm Project