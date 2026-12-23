# 북치기 배치기 로컬 실행

JDK 21과 기존 Docker PostgreSQL 컨테이너를 사용합니다.
컨테이너가 실행 중이면 아래 초기 설정은 한 번만 진행합니다.

## 1. 데이터베이스 준비

기존 PostgreSQL 서버에 접속해 `batchigi`가 없다면 다음 SQL을 실행합니다.
DB 생성 권한이 있는 계정으로 실행합니다.

```sql
CREATE DATABASE batchigi;
```

터미널에서는 아래 명령으로 같은 작업을 할 수 있습니다.
사용자명과 포트는 기존 컨테이너의 접속 정보에 맞춥니다.

```sh
createdb -h 127.0.0.1 -p 5432 -U postgres batchigi
```

## 2. 접속 정보 입력

프로젝트 루트에 `.env`가 없으면 `.env.example`을 복사합니다.
`ORDER_DB_USERNAME`과 `ORDER_DB_PASSWORD`에 기존 PostgreSQL 계정과 비밀번호를 입력합니다.
`ORDER_DB_PORT`는 호스트에 공개된 포트입니다. `.env`는 Git에서 제외됩니다.

## 3. IntelliJ에서 실행

프로젝트 루트를 작업 디렉터리로 두고 `BatchigiApplication`을 실행합니다.
기본 프로필은 `local`이며 서버 주소는 `http://127.0.0.1:8081`입니다.
시작할 때 `schema.sql`로 없는 테이블(`product`, `purchase`)을 생성하고 JPA 매핑을 검증합니다.
기존 테이블과 데이터는 유지됩니다.
아직 API가 없어 루트 경로는 404를 반환합니다.

애플리케이션을 종료해도 다른 프로젝트가 사용하는 PostgreSQL 컨테이너는 그대로 둡니다.

## 4. 도메인 테스트

`./gradlew test`로 주문과 상품의 상태 변경, 만료 대상 조회, 결제와 만료의 충돌 처리를 검증합니다.
저장소 테스트는 `test` 프로필의 H2 메모리 DB에서 같은 `schema.sql`을 사용합니다.
처리량과 판매 재개 지연 시간은 로컬 PostgreSQL에서 측정합니다.
