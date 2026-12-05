\# YOLOv5 및 자세 분석 기반 무인매장 이상 상황 · 안전사고 의심 감지 모바일 모니터링 서비스



\## 1. 프로젝트 소개



경희대학교 모바일웹서비스 FinalTerm 프로젝트



기존 YOLOv5 기반 객체 검출 시스템을 확장하여 무인매장에서 발생할 수 있는 제한 구역 진입 및 쓰러짐 의심 상황을 감지하고, 관리자에게 모바일 알림과 모니터링 기능을 제공하는 서비스이다.



\## 2. 주요 기능



| 기능 | 설명 |

|---|---|

| F1. 제한 구역 진입 감지 | YOLOv5 및 Polygon ROI 기반 제한 구역 진입 이벤트 감지 |

| F2. 쓰러짐 의심 감지 | MediaPipe 기반 신체 자세 분석 및 지속 시간 기반 이벤트 판정 |

| F3. 모바일 자동 알림 | Firebase Cloud Messaging 기반 감시 이벤트 알림 |

| 모바일 모니터링 | 이벤트 대시보드, 목록, 상세 조회 및 관리자 확인 기능 |



\## 3. 시스템 구성



\- Edge System: 영상 분석 및 감시 이벤트 생성

\- Service System: 이벤트 저장, REST API 제공 및 FCM 알림 전송

\- Client System: Android 기반 모바일 모니터링 및 알림 수신



\## 4. 기술 스택



| 시스템 | 기술 |

|---|---|

| Edge System | Python, YOLOv5, PyTorch, OpenCV, MediaPipe |

| Service System | Python, Django, Django REST Framework, SQLite |

| Client System | Android Native App, Java, Gradle |

| Notification | Firebase Cloud Messaging |

| Deployment | PythonAnywhere |

| Version Control | Git, GitHub |



\## 5. 프로젝트 구조



```

FinalTerm\_Evaluation/

├── Edge\_System/

├── Service\_System/

├── Client\_System/

├── docs/

│   └── SOURCE\_IMPORT.md

├── tests/

├── .gitignore

└── README.md

```



\## 6. 실행 환경 및 실행 방법



현재 최종 시스템 개발을 진행 중이며, 실행 환경 구성 및 검증 완료 이후 시스템별 실행 명령어와 의존성 설치 방법을 추가할 예정이다.



\### 환경변수



| 환경변수 | 용도 |

|---|---|

| DJANGO\_SECRET\_KEY | Django 비밀키 |

| DJANGO\_DEBUG | Django 개발 모드 설정 |

| DJANGO\_ALLOWED\_HOSTS | Django 허용 호스트 설정 |

| DJANGO\_HOST | Edge System에서 접근할 Django 서버 주소 |

| DJANGO\_USERNAME | Edge System의 서버 인증 계정 |

| DJANGO\_PASSWORD | Edge System의 서버 인증 비밀번호 |



실제 비밀번호, 인증 토큰 및 비밀키는 Git 저장소에 포함하지 않는다.



\## 7. 개발 진행 현황



\- \[x] 기존 시스템 비교 실험

\- \[x] F1 ROI 알고리즘 사전 검증

\- \[x] F2 자세 분석 알고리즘 사전 검증

\- \[x] F3 적용 전 기존 시스템 동작 검증

\- \[x] 최종 프로젝트 구성 및 기존 소스코드 도입

\- \[ ] 통합 실행 환경 구성

\- \[ ] F1 제한 구역 진입 감지 구현

\- \[ ] F2 쓰러짐 의심 감지 구현

\- \[ ] Django 감시 이벤트 API 구현

\- \[ ] Android 모바일 모니터링 기능 구현

\- \[ ] F3 FCM 자동 알림 구현

\- \[ ] 시스템 통합 테스트 및 성능 검증

\- \[ ] 최종 보고서 및 데모 영상 제작



\## 8. 기존 코드 및 오픈소스 출처



\- 중간평가 프로젝트: https://github.com/wlstp8473/KHU\_MobileWebProject\_Midterm\_Evaluation\_02

\- 기존 코드 도입 기준 커밋: c9d8096

\- YOLOv5: https://github.com/ultralytics/yolov5

\- YOLOv5 License: AGPL-3.0



기존 소스코드 도입 및 초기 변경 내역은 `docs/SOURCE\_IMPORT.md`에 기록하였다.



YOLOv5의 기존 라이선스 및 저작권 표시를 유지한다.

