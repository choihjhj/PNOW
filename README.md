# 📖 PNOW (Place Now)

> **실시간 음식점 예약 서비스 (Spring Boot 기반)**  
> 배포 자동화(CI/CD)와 인증 시스템(OAuth2)을 포함한     
> **운영 가능한 백엔드 서비스 구축 프로젝트**  


---
## 🎯 프로젝트 목적
단순 CRUD 구현을 넘어, 실제 서비스 환경에서 발생하는 문제를 직접 해결하는 경험을 목표로 개발했습니다.     
- GitHub Actions + AWS(CodeDeploy, S3, EC2)를 활용한 CI/CD 자동 배포 구축   
- Spring Security + OAuth2 기반 인증/인가 시스템 설계   
- 동시성, 메모리, 쿼리 성능 문제 해결을 통한 백엔드 최적화 경험   
- 저사양 환경(t3.micro)에서의 운영을 통해 실제 인프라 대응 능력 강화   
     
**“개발 → 배포 → 운영 → 문제 해결”** 까지 전 과정을 경험하는 것을 목표로 한 프로젝트입니다.    
    
---
## 🧭 프로젝트 개요

- **프로젝트명** : PNOW (Place Now)
- **개발 기간** : 2024.02 ~ 2024.05 
- **리팩토링** : 2025.11 ~ 2026.03
- **인원** : 1인
- **서비스 설명** : 네이버 예약을 모티브로 한 실시간 음식점 예약 플랫폼     
   
---     
## 🚀 핵심 기능
 - Google OAuth2 로그인
 - 음식점 예약 / 취소    
 - 예약 가능 시간 조회
 - 예약 알림 메일 발송
 - 실시간 영업 상태 표시   
 - 즐겨찾기 / 검색 기능    
   
---
## 🏗️ 시스템 아키텍처 및 기술 스택

![aws_architecture](/src/main/resources/static/img/aws구조2.png)

### 💻 Backend
- Java 11
- Spring Boot 2.7.17
- Spring Data JPA
- Spring Security
- OAuth2 Client    


### 🗄️ Database
- H2    
- MariaDB (AWS RDS)   



### ⚙️ Infra / DevOps
- AWS EC2
- AWS S3
- AWS CodeDeploy
- GitHub Actions


 
<!-- **Server Port Number** : 9091 -->     

---
## ☁️ 배포 파이프라인 (CI/CD)

> **GitHub → Actions → S3 → CodeDeploy → EC2**

- Push 시 자동 빌드
- 배포 파일 S3 업로드
- CodeDeploy가 EC2에 배포
- 무중단에 가까운 자동 배포 흐름 구성

---
## ⚡ 기술적 문제 해결

### 1. Spring Event와 AFTER_COMMIT을 활용한 트랜잭션 기반 메일 발송으로 데이터 정합성 확보

- **전체적인 아키텍처**

<img src="src/main/resources/static/img/포트폴리오%20아키텍처%20(1.트랜잭션이벤트).png" 
     alt="architecture" 
     width="800">

- **문제**
    - 동일 매장, 날짜, 시간의 중복 예약을 방지하기 위해 복합 UNIQUE 제약조건 적용
    - 동시 예약 시 DB 저장은 실패했지만 예약 성공 메일이 발송되는 문제 발생
- **원인**
    - JPA의 쓰기 지연으로 save()는 실제 INSERT SQL 실행이 지연될 수 있다는 것을 확인
    - 메일 발송이 DB 트랜잭션 커밋보다 먼저 실행되어 데이터 정합성과 메일 발송 결과 불일치
- **해결**
    - **1차 개선: save() → saveAndFlush()**
        - 메일 발송 전에 INSERT SQL을 실행하여 UNIQUE 제약조건 위반을 조기에 확인하도록 개선
        - Flush만으로는 DB 트랜잭션 커밋을 보장할 수 없어 메일 발송 시점과 트랜잭션의 연관성을 보장하기 어렵다고 판단
    - **2차 개선: Spring Event + AFTER_COMMIT**
        - 메일 발송 시점을 DB 트랜잭션 커밋 이후로 보장하기 위해 ApplicationEventPublisher로 메일 발송 이벤트 발행
        - @TransactionalEventListener(AFTER_COMMIT)을 적용하여 DB 커밋 성공 이후에만 메일 발송
        - 기존 @Async를 유지하여 메일 발송을 비동기로 처리하고 예약 처리와 메일 발송의 실행 흐름 분리
- **결과**
    - DB 커밋 실패 시 예약 성공 메일이 발송되는 문제 해결
    - 예약 트랜잭션과 메일 발송의 책임 분리
    - AFTER_COMMIT과 비동기 처리를 통해 데이터 정합성을 확보하면서 메일 발송이 예약 요청 처리에 미치는 영향 최소화
    - 예약 추가 및 취소 메일에 동일한 이벤트 구조 적용   

---

### 2. **JPQL DTO Projection을 활용한 N+1 문제 해결 및 SELECT 쿼리 75% 감소**

- **전체적인 아키텍처**



- **문제**
    - 즐겨찾기 목록 조회 시 Thymeleaf 렌더링 과정에서 N+1 문제 발생
    - 즐겨찾기한 매장 3개 조회 시 총 8회의 SELECT 발생 확인
- **원인**
    - Bookmark → Store → District → City 연관관계가 LAZY 로딩으로 설정되어 연관 엔티티 접근 시 추가 SELECT 발생
    - Thymeleaf에서 엔티티의 연관 필드에 접근하면서 반복적인 DB 조회 발생
- **해결**
    - **1차 개선: JPQL Fetch Join 적용**
        - 연관 엔티티에 대한 반복 조회를 방지하기 위해 FETCH JOIN으로 필요한 데이터를 한 번에 조회
        - N+1 문제는 해결했지만 엔티티를 View에 직접 전달하면서 View와 JPA 엔티티 간 의존성 문제 확인
    - **2차 개선: JPQL DTO Projection 적용**
        - View에 필요한 데이터만 전달하고 엔티티 의존성을 제거하기 위해 DTO 직접 조회 방식으로 전환
        - JPQL SELECT new를 활용하여 필요한 필드만 조회하고 별도의 엔티티 조회 및 DTO 변환 과정 제거
- **결과**
    - 즐겨찾기한 매장 3개 조회 기준 SELECT 8회 → 2회로 감소 (75% 감소)
    - Store, District, City의 개별 조회를 JPQL DTO Projection으로 통합
    - Thymeleaf와 JPA 엔티티 간 의존성 제거 및 조회 구조 개선  

---

### 3. **Spring Security 기반 OAuth2 인증 구조 개선**

- **전체적인 아키텍처**



- **문제**
    - OAuth2 로그인 후 Spring Security의 SecurityContext와 HttpSession에 사용자 정보를 각각 저장하여 인증 정보가 이중 관리되는 구조 발생
    - 로그아웃 시 Spring Security의 인증 정보는 제거되지만 별도 저장한 SessionUserDTO는 세션에 남아 인증 상태 불일치 발생
- **원인**
    - Spring Security가 인증된 사용자 정보를 Authentication의 principal에 저장하고 세션을 통해 관리한다는 점을 충분히 이해하지 못해 별도의 SessionUserDTO를 구현하고 세션에 중복 저장
    - Spring Security의 @AuthenticationPrincipal 기능을 활용하지 않고, 로그인 사용자 정보를 전달하기 위해 별도의 @LoginUser 어노테이션과 LoginUserArgumentResolver를 구현
- **해결**
    - **1차 개선: 중복 세션 저장 로직 제거**
        - Spring Security의 인증 정보에 사용자 정보를 통합하기 위해 CustomOAuth2UserService에서 CustomUserPrincipal을 생성하고 Authentication의 principal로 등록
        - 별도로 구현한 SessionUserDTO와 중복 세션 저장 로직 제거
    - **2차 개선: 커스텀 로그인 사용자 조회 로직 제거**
        - 인증된 사용자의 정보를 컨트롤러에서 직접 전달받을 수 있도록 기존 @LoginUser 대신 Spring Security의 @AuthenticationPrincipal 적용
        - LoginUserArgumentResolver 및 WebConfig 등 불필요한 공통 설정 제거
- **결과**
    - 별도 DTO의 세션 저장을 제거하여 인증 정보의 이중 관리 문제 해결
    - @AuthenticationPrincipal 적용으로 컨트롤러의 사용자 정보 접근 방식 통일
    - 커스텀 ArgumentResolver 제거로 사용자 정보 전달을 위한 불필요한 공통 설정 제거

---    
### 4. **EC2 t3.micro(1GB) 환경의 리소스 최적화 및 DB 의존성 분리를 통한 배포 안정화**

- **전체적인 아키텍처**



- **문제**
    - EC2 t3.micro(1GB RAM)에 Spring Boot 배포 후 서버 응답 지연 및 도메인 접속 불가
    - HikariCP의 Thread starvation 경고와 Housekeeper 실행 지연(최대 10분 55초) 확인
    - 재배포 과정에서 Hibernate의 H2Dialect ClassNotFoundException 발생
- **원인**
    - 제한된 메모리 환경에서 OS와 JVM 간 메모리 자원 부족 가능성 확인
    - 운영 환경에서 사용하지 않는 H2 의존성이 런타임 설정에 포함되어 불필요한 DB 의존성 관리 문제 확인
- **해결**
    - **1차 개선: Swap 메모리 구성**
        - 물리 메모리가 부족할 때 사용할 수 있는 추가 메모리 공간을 확보하기 위해 2GB Swap 영역 구성 및 활성화
        - /etc/fstab에 등록하여 재부팅 후에도 Swap 설정 유지
    - **2차 개선: H2 의존성 설정 변경**
        - 운영 환경에서 사용하지 않는 H2를 테스트 환경에서만 사용하도록 Gradle 의존성을 runtimeOnly에서 testRuntimeOnly로 변경
        - 운영 환경의 DB 의존성을 분리한 후 GitHub Actions와 AWS CodeDeploy를 통해 재배포
- **결과**
    - EC2 인스턴스 사양 변경 없이 Spring Boot 애플리케이션 정상 기동
    - 도메인 접속 및 웹페이지 응답 정상화
    - H2 관련 클래스 로딩 오류 해결 및 운영 환경의 불필요한 DB 의존성 제거
   
---   
## 🧠 핵심 성과
-단순 기능 구현을 넘어   
👉 동시성 / 성능 / 인프라 문제를 직접 해결
- CI/CD 자동화 구축 경험
- OAuth2 기반 인증 시스템 설계 경험
- 저사양 환경에서의 서비스 운영 경험
   
---
## 🔮 향후 개선 방향
- [ ] **Redis** 캐시 적용으로 예약 처리 속도 향상
- [ ] **EC2 인스턴스** 용량 업그레이드로 안정적 배포

---
## 📙 프로젝트 기술 문서 (Tistory Blog)

개발 과정, CI/CD 구축, 문제 해결 과정을 기록한 기술 블로그입니다.

> - 🔧 **[ [CICD] Spring Boot + GitHub Actions + AWS CodeDeploy를 활용한 CI/CD 구축(1) ](https://choihjhj.tistory.com/entry/CICD-Spring-Boot-GitHub-Actions-AWS-CodeDeploy%EB%A5%BC-%ED%99%9C%EC%9A%A9%ED%95%9C-CICD-%EA%B5%AC%EC%B6%951)**
> - 🔧 **[ [CICD] Spring Boot + GitHub Actions + AWS CodeDeploy를 활용한 CI/CD 구축(2) ](https://choihjhj.tistory.com/entry/CICD-Spring-Boot-GitHub-Actions-AWS-CodeDeploy%EB%A5%BC-%ED%99%9C%EC%9A%A9%ED%95%9C-CICD-%EA%B5%AC%EC%B6%952)**

---
## 🧩 ERD 구조
![ERD](ERD.png)

---

## 💥 서비스 주요 화면

| 메인 | 맛집 카테고리                                               | 예약                                                     | 예약 목록                                                 |
|------|-------------------------------------------------------|--------------------------------------------------------|-------------------------------------------------------|
| ![img](/src/main/resources/static/img/PNOW-이미지-0.jpg) | ![img](/src/main/resources/static/img/PNOW-이미지-4.jpg) | ![img](/src/main/resources/static/img/PNOW-이미지-14.jpg) | ![img](/src/main/resources/static/img/PNOW-이미지-8.jpg) |

| 즐겨찾기                                                  | 내 정보                                                   | 검색                                                     | 지난 예약 목록                                               |
|-------------------------------------------------------|--------------------------------------------------------|--------------------------------------------------------|--------------------------------------------------------|
| ![img](/src/main/resources/static/img/PNOW-이미지-9.jpg) | ![img](/src/main/resources/static/img/PNOW-이미지-17.jpg) | ![img](/src/main/resources/static/img/PNOW-이미지-16.jpg) | ![img](/src/main/resources/static/img/PNOW-이미지-15.jpg) |

---

## ✨ Swagger API Docs

- **Swagger UI** : [http://ec2-15-165-144-6.ap-northeast-2.compute.amazonaws.com:9091/swagger-ui/index.html](http://localhost:9091/swagger-ui/index.html)

<details>
  <summary>📘 Swagger UI 미리보기 (클릭해서 보기)</summary>


  <img src="src/main/resources/static/img/localhost_9091_swagger-ui_index.html.png" width="800"/>

</details>

---

## 📚 API Endpoints 요약

| 구분 | HTTP | URI | 설명             |
|------|:----:|:----|:---------------|
| **HOME** | GET | `/` | 홈페이지 조회        |
| **USER** | GET | `/users` | 회원 정보 조회       |
| | PUT | `/users/{id}` | 회원 정보 수정       |
| | DELETE | `/users/{id}` | 회원 탈퇴          |
| **STORE** | GET | `/stores` | 맛집 카테고리 페이지 조회 |
| | GET | `/stores/detail/{id}` | 가게 세부 정보 조회    |
| | GET | `/stores/category/{categoryId}/district/{districtId}` | 가게 목록 조회       |
| | GET | `/stores/search` | 가게 검색          |
| **RESERVATION** | POST | `/reservations` | 예약 등록          |
| | DELETE | `/reservations/{id}` | 예약 삭제          |
| | GET | `/reservations/stores/{storeId}` | 예약 페이지 조회      |
| | GET | `/reservations/{storeId}/availability/{reservationDate}` | 예약 가능 시간 목록 조회 |
| | GET | `/reservations/status/{status}` | 예약 목록 조회       |
| | GET | `/reservations/topbar` | 알림창 예약 목록 조회      |
| **BOOKMARK** | POST | `/bookmarks/stores/{storeId}` | 즐겨찾기 등록        |
| | GET | `/bookmarks` | 즐겨찾기 목록 조회     |
| | DELETE | `/bookmarks/{id}` | 즐겨찾기 삭제        |
| **DISTRICT** | GET | `/districts/city/{cityId}` | 지역 목록 조회       |

---