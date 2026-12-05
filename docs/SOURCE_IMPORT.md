\# 기존 소스코드 도입 기록 (Source Import)



\## 1. 도입 목적



중간평가에서 개발한 YOLOv5, Django, Android 기반 시스템을 재사용하여 FinalTerm 프로젝트의 기반 시스템을 구성한다.



기존 시스템과 신규 기능의 개발 이력을 구분하고, 독립적인 개발 환경을 구축하기 위해 새로운 Git 저장소에서 관리한다.



\## 2. 소스코드 출처



\### 기존 중간평가 프로젝트



\- Repository: https://github.com/wlstp8473/KHU\_MobileWebProject\_Midterm\_Evaluation\_02

\- Branch: main

\- Commit: c9d8096

\- Import Date: 2026-12-06

\- Import Method: Git Archive



\### YOLOv5 오픈소스



\- Project: Ultralytics YOLOv5

\- Repository: https://github.com/ultralytics/yolov5

\- License: AGPL-3.0



기존 YOLOv5의 LICENSE, README.md, CITATION.cff 및 저작권 표시를 유지한다.



\## 3. 시스템별 도입 범위



| 기존 디렉터리 | 최종 디렉터리 | 도입 파일 수 |

|---|---|---:|

| YOLOv5 | Edge\_System | 144 |

| PhotoBlogServer | Service\_System | 33 |

| PhotoViewer | Client\_System | 56 |

| 합계 | - | 233 |



\## 4. 소스코드 무결성 검증



Git Archive를 통해 추출한 파일과 최종 프로젝트에 복사한 파일의 SHA-256 해시값을 비교하였다.



| 시스템 | 검증 파일 | 일치 | 불일치 |

|---|---:|---:|---:|

| Edge\_System | 144 | 144 | 0 |

| Service\_System | 33 | 33 | 0 |

| Client\_System | 56 | 56 | 0 |

| 합계 | 233 | 233 | 0 |



\- 필수 파일 존재 여부: 11/11 확인

\- 제외 대상 미포함 여부: 12/12 확인

\- 기존 중간평가 Git 커밋 및 작업 상태 유지 확인



위 결과는 초기 소스코드 도입 시점의 무결성 검증 결과이다.



\## 5. 초기 보안 설정 및 파일 정리



| 변경 대상 | 변경 내용 | 변경 목적 |

|---|---|---|

| Service\_System/mysite/settings.py | SECRET\_KEY 환경변수 전환 | 비밀키 노출 방지 |

| Service\_System/mysite/settings.py | DEBUG 환경변수 전환 | 개발 및 배포 환경 분리 |

| Service\_System/mysite/settings.py | ALLOWED\_HOSTS 환경변수 전환 | 환경별 서버 주소 관리 |

| midterm\_test\_image.jpg | 삭제 | 불필요한 테스트 이미지 제외 |

| pig.png | 삭제 | 불필요한 테스트 이미지 제외 |

| .gitignore | 공통 제외 규칙 구성 | 민감 정보 및 실행 결과물 관리 |



기존 기능에 대한 본격적인 변경 이전에 보안 설정과 프로젝트 관리 환경을 정리하였다.



\## 6. Git 관리 제외 대상



\- Python 가상환경 및 캐시

\- Django SQLite 데이터베이스

\- 사용자 업로드 이미지

\- Android 빌드 결과물

\- local.properties 및 환경변수 설정 파일

\- 인증키 및 Firebase 설정 파일

\- AI 모델 가중치

\- 실험 영상 및 실행 결과



\## 7. 신규 개발 범위



\- F1: ROI 기반 제한 구역 진입 감지

\- F2: MediaPipe 기반 쓰러짐 의심 감지

\- F3: FCM 기반 모바일 자동 알림

\- 감시 이벤트 저장 및 REST API

\- Android 모니터링 대시보드 및 이벤트 확인 기능



신규 기능은 기존 코드 도입 커밋 이후 별도의 개발 커밋으로 관리한다.



\## 8. 기존 프로젝트 보존



기존 중간평가 프로젝트와 Baseline 비교 실험 환경, 알고리즘 사전 검증 환경은 최종 프로젝트와 독립적으로 보존한다.



\- Midterm\_Evaluation\_02

\- Baseline\_Study

\- Pose\_Study



F1 및 F2 사전 검증 코드는 신규 기능 개발 단계에서 선별하여 도입한다.

